# IA-07.2.1 — Diagnóstico y persistencia del historial IA

**Estado:** en revisión. **Responsable:** por asignar. **Actualizado:** 2026-12-02.

## Objetivo y alcance

Corregir exclusiones de conversaciones hoteleras legítimas y distinguir omisiones
por privacidad de fallos de MongoDB. Sin cambios en proveedores, frontend,
sesiones, CSRF, endpoints, dependencias, timeouts ni configuración de Atlas.

## Causa comprobada y flujo

El filtro anterior buscaba subcadenas como `reserva`, `contraseña`, `correo` y
`token` en pregunta **y** respuesta. Por ello, «puedes reservar» y «no compartas
tu contraseña» impedían guardar, aunque el proveedor y MongoDB estuvieran sanos.
Es un defecto reproducible; no demuestra por sí solo qué ocurrió en cada petición
del despliegue Atlas, que no se contactó durante esta implementación.

AiChatController obtiene o crea una sesión anónima, genera la respuesta, escribe
el JSON y ejecuta `flushBuffer()` antes de llamar a `AiChatService.completed()`.
Un error al escribir/flush impide esa llamada; un flush no acredita recepción por
el navegador. No se exige login. El catálogo verificado sigue el mismo cierre.

`completed()` omite intercambios interrumpidos o sensibles. Si admite el contenido,
AiHistoryService construye el documento con identidad derivada, modelo activo y
30 días de retención. AiHistoryRepository inserta y luego renueva mediante `$max`
los registros vigentes de la misma identidad/conversación. No es una transacción:
un fallo de renovación puede dejar la inserción hecha. No hay reintento automático.

## Privacidad y resultados observables

Se permiten menciones genéricas sobre reservas y seguridad. Se siguen rechazando
emails, teléfonos/documentos numéricos largos, claves con prefijos conocidos,
JWT, datos bancarios, asignaciones de credenciales y declaraciones personales o
de reservas privadas. Posesivos como «mi contraseña» se consideran ambiguos y se
rechazan conservadoramente. Fechas ISO válidas siguen admitidas; normalización
Unicode NFKC y eliminación de caracteres de formato evitan algunas evasiones.

No se almacena parcialmente ni se registra el texto rechazado. Los patrones no
constituyen detección universal de datos personales en lenguaje libre; nombres
sin contexto, secretos sin formato reconocible u ofuscaciones arbitrarias pueden
escapar. No introducir información privada en el chat. El filtro compartido también
protege entrada/contexto de Groq, sin modificar GroqClient.

Eventos INFO: `AI_HISTORY result=SKIPPED_PRIVACY`, `SKIPPED_INTERRUPTED`, `STORED`.
Eventos WARN: `AI_HISTORY result=UNAVAILABLE operation=WRITE|READ`.
STORED significa inserción y renovación completadas; UNAVAILABLE no asegura que
no haya una inserción parcial. No se registran contenido, IDs, modelo libre,
credenciales, cookies, URI, mensajes de excepción ni stack traces.
Un fallo de escritura no invalida la respuesta ya enviada al navegador.

## Base, colección e índices

`spring.mongodb.uri` recibe MONGODB_URI; su defecto local apunta a `icastay_ai`.
La variable activa reemplaza ese defecto: no se fuerza una base mediante código.
AiConversationDocument declara `@Document(collection="ai_conversations")` mediante
su constante; `id` es `_id` BSON String y fechas son BSON Date.

Al arrancar, `AI_HISTORY_TARGET databaseExpected=true collectionExpected=true`
confirma que **el MongoTemplate efectivo** apunta a `icastay_ai.ai_conversations`.
Solo compara metadatos locales; no conecta, no prueba autenticación, no enumera
documentos y no crea índices. Valores false requieren revisar la configuración
efectiva en un entorno seguro, sin imprimir URI. No se registran nombres alternativos.

Índices previstos, coherentes con mapeo y consultas:

- `owner_conversation_created`: `{ownerReference:1, conversationId:1, createdAt:-1, _id:-1}`.
- `expires_at_ttl`: `{expiresAt:1}`, `expireAfterSeconds:0`.

Las lecturas filtran propietario, conversación, esquema y caducidad; el TTL es
limpieza adicional. `auto-index-creation:false` y AiHistoryIndexes solo define el
plan: no se afirma que estos índices existan en Atlas. Su ausencia por sí sola no
impide insertar. No se crean ni cambian índices en este incremento.

## Validación manual en Atlas (pendiente, no ejecutada)

Este procedimiento **escribe un intercambio sintético** mediante el flujo normal;
ejecutarlo únicamente cuando se autorice la comprobación real. Usa el backend ya
configurado: no copiar URI/contraseña a comandos, logs, capturas ni archivos.

1. Reiniciar con estos cambios y comprobar ambos indicadores de AI_HISTORY_TARGET.
   CONNECTED, arranque y health no acreditan permisos de lectura/escritura.
2. Consultar solo la pestaña Indexes de `icastay_ai.ai_conversations` en Atlas y
   comparar claves, orden y TTL con lo anterior. No editar índices ni permisos.
3. En una sesión nueva del chatbot, enviar únicamente:
   «¿Cómo puedo reservar alojamiento en Ica? Diagnóstico faro azul.»
   No utilizar datos personales, credenciales ni una conversación real previa.
4. Esperar `AI_HISTORY result=STORED` antes de consultar historial: el JSON se envía
   antes de guardar y una lectura inmediata puede adelantarse a la inserción.
   Si aparece SKIPPED_PRIVACY, revisar solo ese intercambio sintético. Si aparece
   UNAVAILABLE, no repetir automáticamente: la inserción podría haberse completado.
5. En Atlas, filtrar exactamente por
   `{question: "¿Cómo puedo reservar alojamiento en Ica? Diagnóstico faro azul."}`
   y proyectar únicamente `{_id:1, schemaVersion:1, model:1, createdAt:1, expiresAt:1}`.
   Confirmar documento y fechas; no explorar ni exportar conversaciones ajenas.
6. Recuperar el historial desde el mismo navegador/cookie (GET existente
   `/api/v1/ai/conversations/current`); comprobar el intercambio sintético.
   La escritura/renovación reconocida y esta lectura, usando la configuración real
   del backend, verifican acceso efectivo; leer con la cuenta web de Atlas no
   sustituye la prueba de lectura con las credenciales de la aplicación.
7. No borrar ni cambiar documentos. La limpieza depende del TTL ya desplegado;
   si falta, dejar constancia del registro sintético para limpieza futura autorizada.

Si falla: distinguir objetivo incorrecto, privacidad, interrupción y UNAVAILABLE.
Investigar autenticación/permisos o latencia mediante herramientas seguras del
operador, sin activar logs de comandos/cuerpos del driver. Los límites existentes
de 2–3 segundos se mantienen: no hay evidencia para aumentarlos.

## Criterios de aceptación y pruebas

- Orientación hotelera y menciones genéricas de seguridad admitidas en ambos lados.
- Datos sensibles y divulgaciones ambiguas rechazados en pregunta o respuesta.
- Persistencia y recuperación anónimas; finalización posterior a flush y exclusión
  ante desconexión/interrupción.
- Cuatro resultados sanitizados, sin contenido, identificadores ni excepciones.
- Mapeo/índices, inserción, renovación y aislamiento probados con MongoDB local.
- Suite backend, compilación y `git diff --check`; sin operaciones contra Atlas.

La prueba de arranque IA deja de asumir que V2 es la última migración: comprueba
que hay una versión aplicada, ninguna pendiente y validación Flyway correcta.
El repositorio ya contiene migraciones posteriores; no se modificó ninguna.

## Validación ejecutada — 2026-12-02

- Selección IA inicial: 216 pruebas aprobadas sin omisiones. La suite final incluye
  además dos regresiones de asignaciones explícitas de credenciales.
- `mvn.cmd -f backend/pom.xml test`: **469 aprobadas**, cero fallos, errores u omitidas.
- `mvn.cmd -f backend/pom.xml -DskipTests compile`: BUILD SUCCESS.
- `git diff --check`: correcto.

PostgreSQL 18 temporal en `127.0.0.1:55439/icastay_ai_infra_test`; MongoDB 9 temporal
en `127.0.0.1:27028`, bases `icastay_ai_test_*`. Directorios temporales propios,
entorno de pruebas explícito y servicios detenidos al finalizar. La prueba de
indisponibilidad apunta deliberadamente a un puerto local sin MongoDB (27029).
No se utilizaron credenciales, documentos ni servicios Atlas. No hubo commit ni push.

Referencias: [spec IA](ai-assistant.md), [Groq](ai-groq.md),
[arquitectura](../architecture/architecture.md).
