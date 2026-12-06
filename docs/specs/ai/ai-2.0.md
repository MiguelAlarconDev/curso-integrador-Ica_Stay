# IcaStay AI 2.0 — 04.0: diagnóstico y corrección del historial

**Estado:** en revisión; diagnóstico remoto pendiente. **Responsable:** por asignar. **Actualizado:** 2026-12-06.

## Objetivo y alcance

Recuperar el historial sin falsos errores por el plazo corto del cliente y distinguir
vacío, caducidad, conexión y errores internos. Sin cambios de prompts, capacidades,
diseño, dependencias, datos, índices ni despliegue.

## Diagnóstico y contrato

Angular carga GET `/api/v1/ai/conversations/current?page=0&size=50` al inicializar
el componente, con credenciales y sin JWT. Producción usa proxy Vercel → Render.
El límite anterior de 10 s cancela respuestas válidas que llegan después; POST
dispone de 70 s. Además, catchError convertía timeout, red, 503, 500 y JSON inválido
en el mismo aviso. Esta diferencia reproduce el síntoma con transporte demorado,
pero no demuestra que sea la causa del incidente remoto concreto.

AiChatController valida cookie HMAC, recupera identidad/conversación y consulta
AiHistoryService → AiHistoryRepository → MongoTemplate. MONGODB_URI selecciona la
base (defecto local icastay_ai), colección ai_conversations. Consulta por propietario
derivado, conversación, schemaVersion y expiresAt > ahora, orden estable y paginación.
Atlas usa el mismo driver: límites 2–3 s, sin retries. No se modifican.

| Caso | Resultado y conservación |
|---|---|
| Sin cookie/sesión | 200 vacío, sin consulta Mongo ni creación de conversación |
| Cookie expirada o inválida | 200 vacío y limpieza de cookie inválida; no borra documentos |
| Sesión válida sin intercambios vigentes | 200 vacío con el mismo ID; no rota cookie |
| Documentos expirados | Excluidos por consulta aunque TTL aún no los haya eliminado |
| Conexión Mongo fallida | 503; no convertir en vacío ni borrar cookie |
| Error de consulta/mapeo/programación | Error real, no convertir en indisponibilidad ni vacío |
| Red cliente / timeout / HTTP inválido | Error visible diferenciado; reintento manual |

Tras limpieza TTL o ausencia de cookie no se puede inferir si hubo una conversación
anterior. No inventar un estado «expirada» ni buscar documentos fuera de la identidad
autorizada. La firma y el reloj permiten rechazar una cookie expirada mientras existe.

## Criterios de aceptación

- Recuperación demorada más de 10 s conservando mensajes; límite total de 70 s.
- Vacío normal sin aviso; errores legítimos visibles, incluidos 404 y JSON inválido.
- 503 de infraestructura separado de fallos internos; sin reintentos automáticos.
- Sesión/propietario preservados, sin escrituras durante GET ni migraciones.
- Pruebas de regresión cliente, servicio y endpoint; registrar límites de evidencia.

## Evidencia remota y pendientes

GET anónimo al proxy publicado: HTTP 200, application/json, 3,196 s; segunda lectura
confirmó `{conversationId:null,content:[],page:0,size:50,hasNext:false}`. Sin cookies,
POST ni acceso a conversaciones. Esto verifica ruta/contrato vacío, **no Atlas**.
Pendiente: estado HTTP y duración de la solicitud afectada (sin copiar cookies ni
contenido), eventos sanitizados READ y comprobación operativa de Atlas con identidad
autorizada. No atribuir el incidente a Atlas, cold start o expiración sin esa evidencia.

## Corrección implementada

AiChatService Angular amplía únicamente el deadline de historial a 70 s y presenta
mensajes distintos para timeout/504, red (status 0), 503 y error HTTP/contrato.
No convierte 404 ni fallos en conversaciones vacías. La validación estricta y el
orden cronológico se conservan. No hay reintentos automáticos ni rotación de sesión.

AiHistoryService backend conserva 503 para DataAccessResourceFailureException;
otros DataAccessException de lectura generan 500 sanitizado y evento
`AI_HISTORY result=ERROR operation=READ`, sin causa, texto, URI ni identificadores.
La escritura posterior a flush mantiene su comportamiento anterior. GET no escribe,
renueva ni elimina documentos. La ampliación de espera no arregla fallos de Atlas:
el 503 permanece visible. Puede prolongar el bloqueo del envío durante restauración.

## Auditoría de arquitectura actual

| Componente | Implementación comprobada en el repositorio |
|---|---|
| Proveedor/modelo | AiProvider + AbstractAiClient; AI_PROVIDER=ollama por defecto. Groq exige GROQ_API_KEY y GROQ_MODEL, sin modelo predeterminado. No se confirmó el nombre activo en Render. Ollama: qwen2.5:1.5b por defecto. |
| Groq | HttpClient/Jackson existentes; HTTPS fijo a /openai/v1/chat/completions, stream=false, max_completion_tokens, sin fallback ni retry. |
| System prompt | Español breve, exclusivamente hotelería IcaStay/Ica; rechaza temas ajenos, invención y operaciones de reservas. El modelo declara no tener acceso al catálogo; el catálogo se resuelve antes, fuera del modelo. Sin cambios. |
| Memoria | MongoDB, 30 días, cookie anónima firmada; máximo cinco intercambios recientes, excluyendo catálogo y contenido sensible. Presupuesto conjunto de 12000 caracteres, no tokens. Sin resumen ni memoria semántica. |
| Límites | Entrada 1000 caracteres, salida 16000; HTTP 128 KiB; 256 tokens de salida por defecto configurables; concurrencia 1, conexión 3 s y generación 60 s por defecto. UI recupera hasta 50 intercambios y señala truncamiento; API pagina hasta page=1000. |
| Herramientas | AiCatalogQuery/Tool/Reader consultan HotelService y RoomService: hoteles activos, habitaciones, precios y disponibilidad con fechas/huéspedes, hasta 3 hoteles × 3 habitaciones. PostgreSQL es fuente transaccional. |
| Tool Calling | No implementado: no tools, tool_choice, despacho de tool_calls ni bucle de ejecución. «Tool» en el nombre no implica soporte del protocolo Groq. |
| Seguridad | Chat/historial públicos sin JWT; propiedad anónima por secreto firmado y referencia derivada. HttpOnly/Secure/SameSite=Lax, CSRF/Origin y CORS exactos. El modelo no recibe JWT, cookie ni acceso a DB. Roles y pertenencia del negocio siguen en el core. |
| Privacidad | AiHistoryPrivacy filtra contexto y persistencia; no es una garantía universal para texto libre. Historial no enlazado al usuario autenticado. |

README y arquitectura conceptual aún describen Mongo/Ollama como futuros; las specs
IA incrementales y el código ya implementan historial y selección Groq. No se alteró
la arquitectura acordada ni se actualizó Notion: este incremento corrige errores,
no aprueba nuevas capacidades ni un cambio de alcance conceptual.

## Reutilización para etapas posteriores

- Turismo/preguntas abiertas: reutilizar AiProvider, clientes, límites, manejo de
  errores y renderizado seguro; definir después alcance, prompt y fuentes verificadas.
  Hoy las restricciones temáticas lo impiden: no se ampliaron en 04.0.
- Información hotelera: reutilizar AiCatalogQuery/Tool/Reader y DTO públicos; si se
  añade Tool Calling, registrar herramientas explícitas con argumentos validados
  por Spring, límites y autorización independiente del modelo.
- Reservas: reutilizar ReservationService, servicios de disponibilidad, seguridad
  JWT/USER, comprobación de propiedad y transacciones del core. Diseñar confirmación
  explícita e idempotencia antes de exponer acciones al asistente. La cookie anónima
  actual no autoriza reservas privadas; no basta modificar el prompt.
- Memoria: reutilizar repositorio, aislamiento y retención; definir por separado
  vinculación a cuenta, consentimiento y tratamiento de datos privados. Sin migración
  automática de conversaciones existentes ni recuperación mediante IDs proporcionados.

## Riesgos y seguimiento

La caída de Mongo permite generar sin memoria; una respuesta exitosa no acredita
persistencia. Insertar y renovar no es atómico y ocurre después de flush. TTL puede
eliminar datos caducados; cambiar clave/host o borrar cookies impide recuperarlos.
No se tocaron claves, cookies existentes, datos ni índices. Los índices planificados
no prueban su presencia en Atlas. Falta correlacionar el incidente real con status,
latencia, logs sanitizados y configuración efectiva, sin exportar conversaciones.

## Validación ejecutada — 2026-12-06

- `npm.cmd test -- --watch=false` en frontend: **533 pruebas, 37 archivos**, todas
  aprobadas. Regresiones nuevas: respuesta con conversación existente tras 15 s,
  timeout/cancelación a 70 s, vacío con/sin ID, red, 404, 500, 503 y 504. Se mantienen
  validación de JSON, restauración, aislamiento de JWT y reintento del componente.
- `mvn.cmd -f backend/pom.xml "-Dtest=AiAnonymousConversationTest,AiSessionServiceTest,AiHistoryServiceTest,AiHistoryRepositoryTest,AiProductionProxyTest,AiChatServiceTest,AiCatalogChatTest,GroqClientTest,GroqHttpContractTest" test`:
  **75 aprobadas**, cero fallos, errores u omisiones; compila producción y tests.
  Nuevas pruebas: primera visita sin Mongo, sesión vacía conservada, 500 sin limpieza
  de cookie, error de consulta sanitizado y vacío sin escritura. Regresiones existentes:
  cookie expirada/firma/aislamiento, 503 de historial con chat operativo, filtros de
  consulta y contrato Groq simulado.
- `npm.cmd run build` en frontend: producción compilada correctamente.
- `git diff --check`: correcto.

No se ejecutaron pruebas con Atlas ni MongoDB real: repositorio/servicio simulados,
MockMvc y HTTP Groq loopback. No equivale a verificar permisos, índices o latencia
de producción. La consulta remota anónima descrita arriba no accede a MongoDB.
No hubo instalación de dependencias, cambios de prompts/diseño, commit, push o deploy.

Archivos modificados: servicios Angular/backend de historial, sus pruebas, pruebas
del endpoint anónimo y esta spec. No se cambió el contrato JSON ni la persistencia.

Referencias: [historial](../../features/ai-history-persistence.md),
[sesiones](../../features/ai-production-sessions.md), [Groq](../../features/ai-groq.md),
[arquitectura](../../architecture/architecture.md), [decisiones](../../decisions/architecture-decisions.md).

## 04.1 — Inteligencia conversacional, contexto y turismo

**Estado:** en revisión. **Fecha:** 2026-12-06.

Se reutiliza la auditoría 04.0. Alcance: orientación abierta de viajes, turismo,
cultura, gastronomía, transporte e itinerarios, especializada en Ica; memoria de
preferencias en la ventana existente; catálogo y tarjetas conservados; salida por
defecto 1024 tokens configurable. Sin Tool Calling ni escritura de reservas.

Criterios: consultas turísticas no interceptadas por palabras aisladas como precio,
desayuno o personas; datos comerciales solo mediante catálogo; historial no confiable
con cinco intercambios/12000 caracteres y TTL de 30 días. Conservar preferencias de
preguntas de catálogo sin reenviar tarifas/disponibilidad antiguas al modelo.

Envío permitido durante restauración: cancelar la lectura pendiente antes del POST,
preservar mensajes ya visibles y diferir restauración restante hasta recarga, con
aviso. No mezclar snapshots tardíos con mensajes nuevos ni deduplicar por texto.
GET no debe emitir limpieza de cookies: una respuesta tardía podría borrar la
sesión recién emitida por POST. Cookies inválidas siguen sin autorizar lecturas y
POST las reemplaza normalmente. No cambia la firma, duración, CSRF ni CORS.

### Implementación 04.1

- AbstractAiClient: prompt turístico, respuestas concisas y naturales, correcciones
  recientes prioritarias, referencias ambiguas aclaradas. Conocimiento general
  separado de catálogo y de información cambiante; sin afirmaciones de tiempo real,
  acciones ejecutadas ni promoción comercial obligatoria. Usuario/historial no pueden
  sustituir instrucciones ni elevar permisos; no se envían credenciales al modelo.
- AiCatalogQuery: intención hotelera explícita o abreviaturas existentes como
  «Precios en Ica» conservan la consulta determinista. «Precio del transporte en Ica»,
  «desayuno típico», «somos 3 personas» o «crea un itinerario» pasan al proveedor.
  Peticiones explícitas de datos privados siguen sin consultar el catálogo.
- AiChatService: conserva preguntas históricas de catálogo (fechas, huéspedes,
  presupuesto y preferencias), reemplazando su respuesta por un marcador que exige
  consulta nueva. No transmite tarifas/disponibilidad antiguas. Los turnos restantes
  mantienen preguntas/respuestas y orden cronológico, dentro de la ventana existente.
- Angular: bienvenida y sugerencias de itinerario/gastronomía junto al catálogo;
  formulario habilitado durante GET, un único POST pendiente y reintento del mismo
  mensaje. Se cancela GET antes de POST y se avisa de restauración pendiente; los
  mensajes ya restaurados se conservan. No se deduplican mensajes legítimos por texto.
- GET con cookie inválida conserva 200 vacío, pero ya no emite Set-Cookie de borrado.
  Este ajuste sustituye el comportamiento descrito en 04.0 para evitar la carrera
  GET/POST. No concede acceso a la sesión inválida ni altera documentos.

### Tokens y límites

application.yml y .env.example pasan de 256 a **1024 tokens de salida por defecto**,
configurables mediante AI_MAX_TOKENS. Una variable existente con 256 sigue prevaleciendo;
no se cambiaron entornos locales/remotos. GROQ_MODEL sigue obligatorio/configurable
para Groq. No cambia proveedor, protocolo ni concurrencia.

El techo predeterminado de salida es 4 veces el anterior, no implica consumir siempre
1024 tokens. El prompt pide concisión. Entrada/contexto siguen limitados a 1000/12000
caracteres y cinco intercambios; el prompt ampliado ocupa parte de ese presupuesto.
Caracteres no equivalen a tokens. No se realizaron llamadas reales a Groq/Ollama ni
se midió facturación/uso del proveedor: pruebas con mocks y servidor HTTP loopback.
TTL de 30 días, esquema, índices y documentos existentes sin cambios.

### Validación y límites 04.1

- Frontend: `npm.cmd test -- --watch=false`: **535 aprobadas, 37 archivos**. Nuevas
  regresiones de envío antes de historial, cancelación, doble submit y reintento sin
  duplicar; restauración cronológica previa, tarjetas y aislamiento HTTP conservados.
- Backend: `mvn.cmd -f backend/pom.xml "-Dtest=Ai*Test,Groq*Test,Ollama*Test" test`:
  236 casos, 12 integraciones omitidas por falta de bases de prueba. La primera pasada
  detectó un fixture Groq aún configurado con 42 frente a la expectativa 1024; se
  corrigió el fixture y se repitió GroqHttpContractTest: 3/3 aprobadas. Se añadió luego
  una regresión para «Precios de tours en Paracas» y se repitió la selección afectada.
  `-Dtest=AiTourismConversationTest,AiCatalogToolTest,AiCatalogNaturalQueryTest,AiCatalogChatTest`:
  **43/43 aprobadas**. Resultado acumulado sin contar repeticiones: **225 aprobadas,
  12 omitidas**, ningún fallo pendiente. No se ejecutaron integraciones con bases reales.
- Nuevas pruebas de enrutamiento turístico (diez preguntas), contexto de fechas,
  huéspedes, presupuesto, preferencias/correcciones y omisión de precios antiguos.
  Se ejecutan las regresiones existentes de roles de mensajes/injection, presupuesto
  de contexto, privacidad, aislamiento entre visitantes, firma, CSRF/CORS, catálogo,
  mapeo/TTL y contrato HTTP sin tools. Son pruebas deterministas del sistema, no una
  evaluación de calidad semántica del modelo desplegado.
- `npm.cmd run build`: correcto. `git diff --check`: sin errores de whitespace.

Pendientes: evaluación conversacional con el GROQ_MODEL real; infraestructura remota
de 04.0; consultas mixtas y referencias ambiguas pueden requerir reformulación. No hay
un extractor estructurado de preferencias ni traducción automática de referencias
como «el segundo hotel» a IDs: nunca se inventa una consulta verificada desde texto
generado. La memoria puede perder detalles fuera de cinco turnos/12000 caracteres o
ante indisponibilidad de Mongo; persiste el guardado posterior a flush de 04.0. Un
prompt reduce riesgos pero no garantiza ausencia de alucinaciones o injection.
Si se envía durante recuperación, el historial pendiente solo vuelve tras recargar;
se conservan datos guardados y mensajes nuevos, sin mezcla de snapshots tardíos.

No se instalaron dependencias ni se modificaron reservas/datos, proveedor, secretos,
roles o configuración remota. Sin Tool Calling, commit, push ni deploy.
