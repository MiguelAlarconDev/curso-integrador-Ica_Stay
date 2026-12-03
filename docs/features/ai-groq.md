# IA-07.1 — Integración de Groq

**Estado:** en revisión. **Responsable:** por asignar. **Actualizado:** 2026-12-02.

## Objetivo y alcance

Ollama para desarrollo local y Groq para producción, seleccionados por configuración.
Esta spec corresponde al incremento solicitado IA-07.1; no reemplaza la auditoría
histórica que comparte ese identificador en `ai-security-review.md`.

## Actores, datos y flujo

Se conservan los endpoints públicos, sesiones anónimas, cookies, CSRF, MongoDB,
historial y tarjetas. AiCatalogTool/AiCatalogReader siguen siendo prioritarios:
los datos verificados proceden exclusivamente de servicios Spring Boot existentes.
El modelo no consulta PostgreSQL, no genera ni ejecuta SQL y no recibe herramientas.
No se incorpora Tool Calling ni dependencia nueva.

AiProvider abstrae generación y nombre del modelo. AbstractAiClient comparte el
prompt existente, cinco intercambios, presupuesto de 12000 caracteres, semáforo
sin cola, cancelación, deadline completo, máximo HTTP de 128 KiB y salida de 16000
caracteres. OllamaClient conserva su protocolo. GroqClient utiliza HttpClient y
Jackson existentes, POST HTTPS fijo a `/openai/v1/chat/completions`, Bearer,
`stream:false`, `max_completion_tokens` y extrae `choices[0].message.content`.
No sigue redirecciones ni reintenta automáticamente; no hay fallback entre proveedores.
El historial registra el modelo configurado del proveedor activo; el catálogo
conserva `icastay-public-catalog-v1` y no vuelve al contexto como hechos actuales.

## Configuración y errores

- `AI_PROVIDER`: `ollama` por defecto; valores exactos `ollama` o `groq`.
- `GROQ_API_KEY`, `GROQ_MODEL`: obligatorios solo con Groq activo. Sin modelo por defecto.
- `AI_BASE_URL`, `AI_MODEL`: configuración existente de Ollama; no redirigen Groq.
- `AI_CONNECT_TIMEOUT`, `AI_RESPONSE_TIMEOUT`, `AI_MAX_TOKENS`,
  `AI_MAX_CONCURRENT_REQUESTS`: mismos límites para ambos proveedores.

Configuración inválida falla al arrancar, sin conectar al proveedor. La clave no
forma parte del JSON, logs ni errores; solo se usa como autenticación del proveedor.
No se envían cookies, JWT, identificadores de sesión, entidades ni datos privados
del backend. Se rechazan preguntas con patrones sensibles antes del HTTP (400) y
se excluyen turnos sensibles del contexto mediante AiHistoryPrivacy. Este filtro
conservador puede rechazar consultas legítimas y no detecta universalmente datos
personales escritos libremente: no debe interpretarse como garantía DLP. No introducir
información privada en el chat; una garantía absoluta sobre texto libre requiere
una política adicional de admisión, fuera de este incremento.

503 por conexión, interrupción o saturación; 504 por timeout; 502 genérico por
respuesta HTTP no exitosa (incluidos 401/403/429), JSON/contenido inválido o tamaño
excesivo. No se exponen cuerpos ni excepciones del proveedor.

## Criterios de aceptación y validación

- Selección y validación condicional sin conexión real.
- Contrato HTTP con servidor loopback, Bearer, modelo, mensajes y límite de salida.
- Errores sanitizados, cancelación, saturación, límites y liberación de capacidad.
- Regresión del catálogo, historial, sesiones y registro del modelo seleccionado.
- Compilación y `git diff --check`; ninguna prueba contra producción.

## Decisiones y pendientes

No se modifican frontend, MongoDB, esquema PostgreSQL ni endpoints. La arquitectura
conceptual anterior describe etapas futuras; las specs incrementales describen el
comportamiento implementado. La selección aprobada se documenta aquí sin cambiar
los contratos históricos. Pendientes: elegir un modelo habilitado para la cuenta,
provisionar variables de entorno y validar operación real por separado. No se
verificó conectividad real con Groq ni se modificó Notion en este incremento local.

Referencia del protocolo: [documentación oficial de Groq](https://console.groq.com/docs/openai).

## Resultado de validación — 2026-12-02

La corrección posterior del filtro y el diagnóstico de persistencia se describen
en [IA-07.2.1](ai-history-persistence.md); no modifica el protocolo del proveedor.

`mvn.cmd -f backend/pom.xml '-Dtest=Ai*Test,Ollama*Test,Groq*Test' test`:
165 casos, 153 aprobados, 12 omitidos, cero fallos y errores. Los omitidos requieren
PostgreSQL/MongoDB aislados no habilitados en esta ejecución. Groq y Ollama se
prueban con mocks y HTTP loopback, sin llamadas a proveedores reales.
`mvn.cmd -f backend/pom.xml -DskipTests compile`: BUILD SUCCESS.
`git diff --check`: correcto. Sin commit ni push.
