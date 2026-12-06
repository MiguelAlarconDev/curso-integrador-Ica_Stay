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

## Bloque 1 — 04.1.1–04.1.4

**Estado:** en revisión. **Fecha de consulta documental:** 2026-12-06.
Se reutilizan las auditorías previas. Alcance: diagnóstico seguro de generación,
base JSON versionada con recuperación textual local, respuestas concisas con evidencia
y Markdown seguro reutilizando RichText. Sin dependencias ni servicios nuevos.

Criterios: máximo tres fragmentos y 2400 caracteres documentales dentro del presupuesto
de contexto existente; fuentes oficiales y fecha en cada fragmento; sin recuperación
por similitud difusa entre Huayhuash y Huacachina. Referencias breves pueden usar la
última pregunta de la sesión, nunca respuestas de otra conversación. Sin evidencia,
el prompt exige reconocer incertidumbre y no inventar fuentes. Logs sin texto de
usuario, cookies, identificadores, cuerpos ni credenciales. Markdown mediante datos
e interpolación, sin HTML arbitrario ni protocolos de enlace peligrosos.

### 04.1.1 — Diagnóstico y respuestas

AiConfiguration conserva la selección AI_PROVIDER y GROQ_MODEL sin cambiar valores
remotos. En este proceso local AI_PROVIDER/GROQ_MODEL/AI_MAX_TOKENS no estaban
definidos; eso no acredita la configuración de Render. No hay acceso a sus variables
o logs en esta sesión. `AI_CONFIG` registra proveedor, modelo configurado sanitizado
y máximo de salida al arrancar. `AI_GENERATION` registra modelo configurado y devuelto,
latencia total en milisegundos, tokens de entrada/salida, finish, HTTP y resultado.
Metadatos ausentes/inválidos: `unknown` o -1, nunca una estimación presentada como uso.
Modelo limitado a caracteres seguros y filtro de secretos; finish solo admite
stop/length/content_filter/tool_calls. Sin cuerpos, mensajes, sesiones ni excepciones.

Groq sigue enviando model/messages/stream=false/max_completion_tokens al endpoint
HTTPS existente y leyendo choices[0].message.content. Se prueba con HTTP loopback.
429/503 se traducen a 503; 408/504 a 504; otros HTTP fallidos y contenido inválido a
502 sanitizado. Sin retries ni fallback. `length` conserva la respuesta parcial con
aviso explícito, dentro de 16000 caracteres; no se cobra otra generación automática.
content_filter/tool_calls no se presentan como respuesta completa. Ollama comparte
la clasificación y usa sus contadores cuando están disponibles. No hay Tool Calling.

### 04.1.2 — Base turística y recuperación

`resources/ai/tourism-v1.json`: 10 resúmenes editoriales con ID, título, palabras clave,
texto, entidad, URL exacta y fecha de consulta. Versionado con el código, cargado una
sola vez e inmutable; validación de versión, IDs, fecha, tamaño y hosts oficiales.
No HTTP en ejecución, embeddings, almacenamiento de consultas ni servicio adicional.

TourismKnowledge normaliza tildes/caja y sinónimos (Nazca/Nasca, autobús/bus,
comida/gastronomía, iqueña/Ica). Puntuación: palabra clave 5, título 3, cuerpo 1;
exige coincidencia en título/clave y puntuación mínima 5. Orden estable, top 3 y
máximo 2400 caracteres incluyendo fuentes. Sin coincidencia, se añade una instrucción
breve de incertidumbre, sin fuentes inventadas. Una referencia breve como «¿y allí?»
puede recuperar usando solo la última pregunta del contexto ya autorizado. No hay
memoria compartida de visitantes ni consultas a Mongo fuera del servicio existente.

La evidencia se incorpora al único mensaje system, separada como material documental,
sin modificar el mensaje del usuario ni elevar instrucciones históricas. Está dentro
de los 12000 caracteres totales y reduce espacio para turnos largos. Se conservan
cinco intercambios, TTL 30 días y máximo de salida configurable 1024. Las preguntas
resueltas por catálogo siguen omitiendo el modelo/RAG y mantienen sus tarjetas.

Fuentes verificadas (resúmenes, sin copiar artículos completos):

- [MINCETUR: sopa seca con carapulcra, ficha 3176](https://consultasenlinea.mincetur.gob.pe/fichaInventario/index.aspx?cod_Ficha=3176): gastronomía chinchana/iqueña.
- [PROMPERÚ: Ruta del Pisco](https://www.peru.travel/es/inspirate/la-ruta-del-pisco-en-ica-un-viaje-de-historia-y-placer): costa sur, tradición vitivinícola y conexión terrestre Lima–Ica. Los tiempos son referencias condicionadas, no horarios actuales.
- [PROMPERÚ: destinos de Ica](https://www.peru.travel/es/inspirate/entre-el-mar-y-el-desierto-destinos-que-debes-visitar-en-tu-viaje-a-ica): Huacachina, Chincha y El Carmen. Se omiten distancias dudosas y afirmaciones medicinales. El itinerario es una propuesta editorial expresamente marcada, no un circuito oficial.
- [SERNANP: Huayhuash](https://www.gob.pe/institucion/sernanp/informes-publicaciones/1945732-zona-reservada-cordillera-huayhuash): ubicación Áncash/Huánuco/Lima; no se afirma vigencia de una categoría legal. Evidencia consultada mediante contenido indexado oficial; apertura directa no disponible en la herramienta.
- [SERNANP: sector Ballestas](https://visitaareasnaturales.sernanp.gob.pe/anps/reserva-nacional-siipg-islas-ballestas/): Paracas/Pisco y pertenencia a RNSIIPG, fauna. Evidencia indexada oficial; sin tarifas/horarios ni garantías de avistamiento o navegación.
- [Ministerio de Cultura: Nasca y Palpa](https://patrimoniomundial.cultura.pe/sitiosdelpatrimoniomundial/lineas-y-geoglifos-de-nasca-y-palpa): ubicación y patrimonio cultural.

### 04.1.3–04.1.4 — Calidad y Markdown

El prompt favorece párrafos breves/listas, evita repeticiones y tablas innecesarias,
exige fuentes pertinentes y distingue evidencia estática de verificación en tiempo
real. No hay garantía semántica absoluta por usar RAG: el modelo aún puede equivocarse.

Se reutiliza RichText con modo `extended` solo en respuestas del chatbot, incluidas
históricas y texto de respaldo de tarjetas. Descripciones de hoteles mantienen su
subconjunto anterior; mensajes del usuario permanecen texto literal. Se renderizan
negritas, cursivas, encabezados, listas, tablas simples y enlaces HTTP(S). HTML,
imágenes y sintaxis no soportada quedan como texto; no innerHTML ni bypass de Angular.
Los enlaces rechazan esquemas peligrosos, URLs relativas, credenciales, controles y
barras invertidas; usan noopener/noreferrer. Tablas con scroll, máximo 12 columnas y
100 filas; no cambios de diseño general ni de datos de tarjetas.

### Riesgos y pendientes del bloque 1

Verificar AI_CONFIG/AI_GENERATION en Render en un despliegue futuro autorizado para
confirmar modelo y uso reales. No se cambió su modelo ni se llamó a Groq/Ollama reales.
Corpus pequeño y estático: mantener fuentes y fecha mediante revisión del JSON;
coincidencia textual no sustituye comprensión semántica. No confirma transporte,
clima, precios, apertura o disponibilidad actual. El presupuesto total no crece, pero
la evidencia ocupa parte de la memoria. La evaluación de calidad con el modelo real
y las integraciones con Atlas siguen pendientes; persisten los límites de 04.0/04.1.

### Validación ejecutada del bloque 1

- Backend: `mvn.cmd -f backend/pom.xml "-Dtest=TourismKnowledgeTest,Ai*Test,Groq*Test,Ollama*Test" test`.
  Se corrigió un constructor de excepción durante compilación y una regresión que
  detectó que el límite de palabra ASCII no reconocía «allí». Se reemplazó por tokens
  normalizados; repetición focalizada de TourismKnowledgeTest,
  AiContextAndCancellationTest, GroqClientTest, GroqHttpContractTest,
  OllamaHttpContractTest y AiTourismConversationTest: **63/63 aprobadas**.
  Resultado acumulado sin repeticiones: **236 aprobadas, 12 integraciones omitidas**,
  sin fallos pendientes. Compilación backend correcta. No bases reales ni proveedor real.
- Frontend: `npm.cmd test -- --watch=false "--include=src/app/features/ai/**/*.spec.ts" "--include=src/app/core/services/ai*.spec.ts" "--include=src/app/shared/rich-text/*.spec.ts"`:
  **85 aprobadas, 6 archivos**. Incluye renderizado Markdown, tablas, enlaces peligrosos,
  HTML inerte, chat, catálogo/tarjetas, historial y contratos HTTP.
- `npm.cmd run build`: correcto; `git diff --check`: correcto.
- Regresiones documentales: Huayhuash fuera de Ica, Huacachina diferenciada,
  carapulcra/sopa seca con fuente MINCETUR, Lima–Ica por carretera con duración
  condicionada; sin evidencia inventada para consultas no cubiertas, fuentes/fecha,
  presupuesto compartido, roles y ausencia de memoria entre llamadas de visitantes.
- Telemetría: tokens reales del payload simulado, metadatos ausentes/maliciosos,
  truncamiento visible, filtros/tool_calls rechazados y HTTP 429/408/503/504.

Sin instalación de dependencias, migraciones, modificación de conversaciones o
reservas, cambios de modelo en Render, commit, push ni deploy.

## 04.2 — Tool Calling nativo (Groq)

**Estado:** en revisión. **Fecha:** 2026-12-06. Se reutilizan auditorías 04.0–04.1.4.

Alcance: Tool Calling OpenAI-compatible de Groq (`tools`, `tool_choice`, mensajes `tool`)
con cinco herramientas de solo lectura: `search_hotels`, `get_hotel_details`,
`get_room_types`, `check_availability`, `calculate_price`. Sin reservas, escritura, SQL
del modelo, dependencias, servicios, API keys ni cambio de proveedor. Ollama no usa tools.

### Implementación 04.2

- `AiChatService`: con proveedor compatible, las consultas completas y los rechazos
  (reservas, datos privados, políticas) siguen en el catálogo determinista; solo las
  consultas incompletas (sin ciudad, fechas relativas, huéspedes/presupuesto) o no
  hoteleras van al bucle. Sin tools se conserva el comportamiento 04.1.
- `GroqClient.chatWithTools`: máximo 4 rondas, 3 llamadas por ronda, 6 ejecuciones,
  un permiso de concurrencia y plazo total comprobado entre rondas. La última ronda
  envía `tool_choice=none`; si el modelo insiste: 502. IDs de llamada validados.
  HTTP 400 en la primera ronda (modelo sin soporte o `tool_use_failed`) degrada una sola
  vez a respuesta sin tools y registra `AI_TOOLS result=PROVIDER_REJECTED`.
- Prompt de tools: sustituye solo las reglas de catálogo; incluye fecha de Perú para
  fechas relativas, pide solo datos faltantes, lista hoteles sin exigir ciudad y trata
  resultados como datos. Conserva RAG, seguridad, historial (5 turnos/12000) y Markdown.
- `ai.tools`: `AiCatalogTools` (allowlist y esquemas), `AiToolReader` (transacciones
  readOnly con timeouts, reutiliza `HotelService`/`RoomService` y sus reglas) y
  `AiToolSession` (validación y estado por petición). Argumentos JSON ≤1000 caracteres,
  sin propiedades extra, tipos/rangos, fechas ISO futuras, ≤30 noches, ≤730 días,
  1–`MAX_GUESTS` huéspedes. `hotel_id`/`room_id` solo si una herramienta los devolvió en
  esta petición. Herramientas desconocidas no se ejecutan. Errores saneados con campos
  `missing`. Resultados ≤3000 caracteres y ≤9000 en total. Log `AI_TOOL` sin argumentos.
- `calculate_price`: revalida disponibilidad y calcula precio por noche × noches, igual
  que `ReservationService`; no crea reservas.
- Tarjetas: construidas solo con resultados de herramientas (máx. 5). Guardia final: si la
  respuesta contiene importes o UUID no devueltos por herramientas, se sustituye por un
  resumen determinista verificado. Fuente `icastay-tools-v1`: el historial no reenvía sus
  precios al modelo.
- Configuración: `AI_TOOLS_ENABLED` (por defecto `true`, solo Groq); `AI_CONFIG` informa `tools`.

### Compatibilidad del modelo

GROQ_MODEL sigue configurable y no está definido localmente; no se accedió a Render ni
se llamó a Groq real. Groq documenta tool use en modelos como `llama-3.3-70b-versatile`,
`llama-3.1-8b-instant` y `openai/gpt-oss-*`; debe verificarse el modelo desplegado. Con un
modelo incompatible se degrada a respuesta sin tools o puede desactivarse con
`AI_TOOLS_ENABLED=false`.

### Validación 04.2

- `mvn.cmd -f backend/pom.xml "-Dtest=AiToolSessionTest,GroqToolCallingTest,AiToolRoutingTest,TourismKnowledgeTest,Ai*Test,Groq*Test,Ollama*Test" test`:
  **267 ejecutadas, 0 fallos, 12 integraciones omitidas**. Primera pasada: una aserción de
  escala BigDecimal en la prueba y contexto de prueba sin `AiCatalogTools` (se hizo opcional
  mediante `ObjectProvider`); ambos corregidos y repetidos.
- Nuevas: listado sin ciudad, disponibilidad/precio con IDs verificados, IDs inventados,
  argumentos inválidos (JSON, extras, tipos, fechas, noches, huéspedes), datos faltantes,
  herramienta desconocida, límite de llamadas y rondas, errores de servicio saneados,
  importes inventados, contexto/historial en el payload, 400/429, IDs de llamada inválidos,
  privacidad previa al proveedor y enrutamiento catálogo/tools.

### Riesgos y pendientes 04.2

Evaluar con el GROQ_MODEL real (selección de herramientas, fechas relativas, latencia y
tokens: cada ronda reenvía el contexto). La guardia de importes es léxica y puede
reemplazar respuestas legítimas que mezclen turismo y catálogo. Fecha de entrada validada
en UTC como `RoomService`: tras las 19:00 de Perú «hoy» puede rechazarse. Las referencias
entre turnos requieren nueva búsqueda porque los IDs no persisten. Sin pruebas con
PostgreSQL real, frontend sin cambios, sin commit, push ni deploy.

## 04.2.1 — Estabilización de Tool Calling en producción

**Estado:** en revisión. **Fecha:** 2026-12-06. QA en Render: `openai/gpt-oss-120b`,
`tools=true`; search_hotels y check_availability OK, calculate_price INVALID y la
siguiente generación HTTP 400. Sustituye los puntos de 04.2 indicados abajo.

### Diagnóstico

- 400: en 04.2 la cuarta ronda (search → check → calc → respuesta) era la última y
  enviaba `tool_choice=none`; GPT-OSS vuelve a llamar herramientas y Groq responde
  `tool_use_failed` («Tool choice is none, but model called a tool»). En rondas > 0 el
  400 se convertía en 502. Causa coherente con la secuencia; sin logs remotos del cuerpo.
- INVALID: `calculate_price` exigía `room_id` verificado en la misma petición y rechazaba
  argumentos extra; el modelo enviaba el número de habitación o campos como noches/presupuesto.
  Además `additionalProperties=false` y rangos en el esquema hacen que Groq rechace con 400
  llamadas que el backend puede validar con error controlado.
- Contrato de mensajes conservado: asistente con `content: null` y `tool_calls`
  (argumentos como cadena JSON), seguido de un mensaje `tool` por cada `tool_call_id`.

### Correcciones

- `tool_choice` siempre `auto`; 5 rondas. Al agotar rondas, en timeout o ante 400 posterior
  no se hace otra generación: respuesta determinista con datos verificados o mensaje de
  recuperación que pide solo los datos faltantes. 400 en la ronda 0 mantiene un único
  degradado sin tools. Nunca se completa con texto inventado.
- Esquemas permisivos (sin `required`, rangos ni `additionalProperties`); validación
  estricta en servidor. Argumentos extra se ignoran (máx. 12). `calculate_price` sin
  `room_id` elige la habitación disponible más económica dentro del presupuesto; un
  `room_id` no verificado se ignora. Nuevo `max_price_per_night`.
- Logs: `AI_TOOL name result reason` (códigos como INVALID_ID, MISSING_DATA, PAST_DATE,
  UNVERIFIED_HOTEL_ID, IGNORED_ARGUMENTS_n) y `AI_PROVIDER_ERROR status code type reason`
  (TOOL_CHOICE_CONFLICT, TOOL_SCHEMA_MISMATCH…) sin mensaje, `failed_generation` ni argumentos.
- Contexto estructurado por conversación (`AiConversationContextStore`): ciudad, hotel
  seleccionado, fechas, huéspedes y presupuesto, solo desde argumentos/resultados validados.
  Memoria acotada (5000 entradas, TTL 6 h), sin precios ni disponibilidad: se reconsultan.
  Se inyecta en el prompt como datos y completa argumentos omitidos. Se pierde al reiniciar.
- Fechas: hoy y mañana en America/Lima en el prompt; validación de entrada con fecha de Lima.
- Respuestas de catálogo: si una herramienta devolvió datos, la respuesta es el resumen
  determinista (criterios, disponibilidad, habitaciones, dirección/descripción publicadas,
  total = precio × noches, aviso de presupuesto y datos faltantes); el texto del modelo se
  descarta. Sin datos de catálogo, el texto del modelo se bloquea solo si contiene UUID o
  importes cercanos a términos de alojamiento no dados por el usuario (corrige falsos
  positivos: presupuesto propio, importes turísticos, «2 noches»).
- Con tools, todas las búsquedas de catálogo usan el bucle (para conservar criterios);
  rechazos y políticas siguen deterministas. Sin tools, comportamiento 04.1 intacto.
- RAG: con evidencia, precios/horarios/distancias/direcciones/operadores/cifras locales solo
  si aparecen en los fragmentos; sin evidencia, solo orientación general.

### Validación 04.2.1

- `-Dtest=AiToolSessionTest,GroqToolCallingTest,AiToolRoutingTest,AiToolConversationTest`:
  **27/27** en la primera ejecución; luego regresión RAG añadida y repetida (GroqToolCallingTest OK).
- `-Dtest=TourismKnowledgeTest,Ai*Test,Groq*Test,Ollama*Test`: **275 ejecutadas, 0 fallos,
  12 integraciones omitidas**.
- `AiToolConversationTest` reproduce los cuatro turnos de QA (20:00 en Lima): «mañana» =
  día siguiente en Lima, contexto entre turnos, presupuesto 200, llamada INVALID recuperada
  sin 400 y total 150.00 × 2 = 300.00 PEN; total inventado del modelo descartado.

### Riesgos y pendientes 04.2.1

Validar en Render con GROQ_MODEL real y revisar `AI_TOOL`/`AI_PROVIDER_ERROR`. `RoomService`
valida «pasado» en UTC: entre 19:00 y 24:00 de Lima una entrada «hoy» puede rechazarse
(error controlado). Contexto en memoria de una instancia. Las respuestas de catálogo son
plantillas: menos naturales, pero verificables. Sin PostgreSQL real, commit, push ni deploy.

## 04.3 — Optimización conversacional y agente de reservas

Contexto: producción confirmó HTTP 429 de Groq (GPT-OSS-120B) y ~3000 tokens de entrada por llamada.

### A. Optimización

- `AiTurnResolver` (Spring, sin LLM): respuestas cortas («4», «mañana por dos noches», «presupuesto
  200», «sí/no»), pedidos simples («hoteles», «precio total») y toda intención de reserva. Solo se
  resuelve si todas las palabras son reconocidas; si no, va al modelo. Un número suelto se interpreta
  según lo preguntado (`awaiting`: hotel → opción, huéspedes, presupuesto); sin pregunta pendiente va
  al modelo. Usa las mismas herramientas validadas: los datos siguen viniendo del catálogo.
- Contexto estructurado en MongoDB (`ai_conversation_contexts`, TTL 6 h, `_id` = owner:conversación,
  lectura filtrada por owner derivado de la cookie, conversación y `expiresAt`), con copia en memoria
  si Mongo falla. Se guarda en `finally`, también ante 429/timeout de Groq. Añade `awaiting`, opciones
  listadas, habitación cotizada, intención y acción pendiente; sigue sin precios ni disponibilidad.
- Sin preguntas duplicadas: nunca se piden datos conocidos; una sola pregunta por respuesta.
- Intención: turismo → camino sin herramientas; alojamiento → herramientas con prompt compacto
  (~40 % del general), 2 turnos de historial (respuestas ≤ 400 caracteres, presupuesto 6000) y sin
  evidencia RAG. Camino general sin cambios (5 turnos/12000).
- 429: `Retry-After` (segundos o fecha HTTP, 1–120 s; 10 s si falta) abre una pausa local compartida;
  no hay reintentos ni llamadas durante la pausa. El cliente recibe 429 + `Retry-After`; si ya hubo
  datos verificados en la ronda, se responden. Angular muestra «Reintenta en N s».
- Fechas de negocio en America/Lima (`ReservationLimits.BUSINESS_ZONE`) en `RoomService` y
  `ReservationService`; los timestamps (retención de 15 min, auditoría) siguen en UTC.

### B. Agente de reservas

- Lecturas («mis reservas») y preparación de tarjetas en el chat, deterministas: los datos personales
  no se envían al proveedor y la respuesta se guarda redactada en el historial (que pertenece al
  navegador, no a la cuenta). Solo rol USER con JWT; anónimos reciben enlace a iniciar sesión.
- Reserva: `calculate_price` nuevo → tarjeta (hotel, habitación, fechas, noches, huéspedes, precio,
  total) persistida en `ai_reservation_actions` ligada a owner, conversación, usuario (hash) y operación
  exacta; vence en 10 min; solo la última tarjeta es válida. «sí» por texto no escribe.
- Única escritura: `POST /api/v1/ai/actions/{id}/confirm` (JWT USER + cookie IA + Origin + flag).
  Transición atómica PENDING→EXECUTING (findAndModify): una sola ejecución concurrente; DONE se repite
  idempotente (retención 24 h). `ReservationService.createQuoted` crea con la habitación bloqueada y
  revierte si el total cambió (PRICE_CHANGED); solapamiento → UNAVAILABLE; ambos exigen nueva tarjeta.
  Se conserva PENDING_PAYMENT, plazo de 15 min y el pago existente (enlace a `/my-reservations/{id}`).
  Recuperación: antes de crear se busca una reserva propia equivalente creada tras la tarjeta.
- Cancelación: no existía regla. Decisión: solo reservas propias PENDING_PAYMENT con plazo vigente
  (`cancelOwnPending`, mismo orden de bloqueo que el pago). Las pagadas no se cancelan: no hay
  política de reembolso. Revisar con el equipo antes de ampliar.
- Flag `icastay.ai.reservation-writes-enabled` (`AI_RESERVATION_WRITES_ENABLED`, por defecto false):
  sin ella no hay tarjetas y el endpoint responde 404.
- Índices (plan, no se aplican solos): `AiAgentIndexes` (TTL `expiresAt` y `retainUntil`).

### Validación 04.3

- Backend completo `mvn -o test`: **571 ejecutadas, 0 fallos, 0 errores, 12 omitidas** (con PostgreSQL local).
- Nuevas: `AiAgentConversationTest` (QA hoteles → presupuesto 200 → «4» → mañana dos noches →
  300.00 PEN sin llamar al modelo; aislamiento; autenticación; confirmación ligada; concurrencia 8 hilos
  = 1 escritura; idempotencia; precio/disponibilidad cambiados; expiración; cancelación; flag; historial
  redactado), `AiRateLimitTest`, `AiConversationContextStoreMongoTest` (Mongo simulado),
  `AiActionControllerTest`, `ReservationAgentRulesTest`, `RoomServiceLimaDateTest`.
- Frontend: pruebas IA focalizadas 79/79; suite completa 547/547; `ng build` correcto.

### Riesgos y pendientes 04.3

Sin Mongo real en pruebas (atomicidad verificada con almacén en memoria y consultas simuladas); crear
índices en Atlas. Reducción de tokens no medida contra Groq real. El resolver es léxico (español).
Proveedor sin tools (Ollama) no usa el resolver. QA de escrituras antes de activar el flag.
Sin commit, push ni deploy.

## 04.4.1 — Nueva conversación

- Cabecera del chat: botón `MessageSquarePlus` (Lucide) con `aria-label`/`title` «Nueva conversación».
  Reinicia directamente, sin `confirm` nativo, alertas ni modales (corrección QA final); se deshabilita
  mientras se reinicia (sin reinicios concurrentes).
- Backend: `POST /api/v1/ai/conversations` (público, CSRF por Origin, CORS con credenciales) conserva el
  secreto de la cookie (mismo propietario anónimo) y firma un `conversationId` UUID v4 nuevo. El historial,
  el contexto estructurado y las tarjetas se consultan por conversación, así que la anterior deja de
  aplicarse; sus confirmaciones PENDING pasan a STALE (`expireConversation`) y además ya no coinciden con
  la cookie (404). No se borra nada: los documentos expiran por TTL. JWT y reservas no cambian.
- Frontend: cancela la recuperación de historial y la respuesta en curso antes de pedir la nueva
  conversación (evita que su cookie o su contenido lleguen después); un contador de generación ignora
  callbacks tardíos. Al éxito restaura bienvenida y sugerencias y limpia mensajes, errores y tarjetas;
  si falla, conserva la conversación y muestra el error. Al recargar, el historial de la nueva cookie
  está vacío.
- Validación: `AiNewConversationTest` (propietario conservado, contexto aislado, tarjeta obsoleta STALE/404,
  sin cookie, CSRF) y regresión IA backend 290 ejecutadas, 0 fallos, 12 omitidas;
  `ai-chat-new-conversation.spec.ts` (botón, reinicio sin diálogo, historial pendiente y respuesta tardía,
  error) y suite frontend 552/552; `ng build` y `test:lucide` correctos.
- Riesgo residual no probado en navegador real: la respuesta abortada podría aplicar su cookie si sus
  cabeceras llegan después de la nueva; el aborto previo lo hace improbable, no imposible.

## 04.4.2 — Correcciones finales del QA

Contexto: producción confirma 0 errores 429, persistencia MongoDB y 75 % de consultas resueltas sin Groq.

- Huéspedes en lenguaje natural (`AiTurnResolver`): «una persona», «dos personas», «somos/seremos tres»,
  «cuatro huéspedes», «para mí», «solo yo», «viajo sola», «una sola persona». «Para mi pareja» no cuenta
  como 1 y pasa al modelo. Se mantienen el contexto y el límite 1–4. «Busco/necesito una habitación en
  Ica…» se resuelve sin modelo (habitación/cuarto como búsqueda de alojamiento).
- Disponibilidad (`AiToolSession`): antes se consultaban solo 3 hoteles y luego se filtraba. Ahora se
  comprueban hasta 10 candidatos y se presentan 3: primero dentro del presupuesto, luego disponibles,
  luego sin disponibilidad (orden de catálogo dentro de cada grupo).
- Precio: «precio total» con varias opciones disponibles calcula el total de cada una (máx. 3) en vez de
  preguntar antes; muestra precio por noche, noches y total, y deja elegir por número o nombre. Sin
  disponibilidad lo explica y no calcula un total.
- Markdown (`rich-text-parser`): tablas con separadores cortos (`|--|`), filas irregulares (se completan
  o recortan) y `\|` literal. En el chat, `---`, `***` y viñetas vacías ya no se muestran como guiones sueltos.
- Turismo: máximo 150 palabras salvo petición explícita, sin tablas salvo petición, sin marcas 【】
  (también se eliminan de la salida) y datos locales concretos solo con respaldo de la evidencia.
- Nueva conversación sin diálogo nativo (ver 04.4.1).
- Validación: `AiFinalQaTest` (regresión «Busco una habitación en Ica para una persona» → «mañana por dos
  noches» → «presupuesto 500» → «precio total» sin llamadas al modelo; sin disponibilidad; huéspedes;
  límite; acompañantes), `AiAnswerStyleTest`, specs de rich-text y nueva conversación; resultados de las
  suites en el informe de la entrega.
- Límites: el límite de 150 palabras depende del modelo (solo instrucción); no se cambió el modelo ni se
  activaron escrituras.

## 04.4.3 — Cierre de seguridad e idempotencia del agente de reservas

Corrige los bloqueantes de la auditoría final (recuperación heurística sin pruebas y MongoDB sin probar).

- PostgreSQL es la fuente de verdad: Flyway `V5__ai_reservation_operations.sql` crea
  `ai_reservation_operations(action_id PK, operation CREATE|CANCEL, guest_user_id, reservation_id, created_at)`
  con FKs y único `(reservation_id, operation)`. Tabla nueva: no altera `reservations` ni filas existentes.
- `ReservationService.createQuoted(..., actionId)` y `cancelOwnPending(..., actionId)` insertan la clave en la
  misma transacción que la escritura. La clave se lee después de bloquear la habitación (y la reserva al
  cancelar), así que ejecuciones concurrentes de la misma clave se serializan y la posterior devuelve el
  resultado confirmado. Un precio cambiado revierte también la clave. Misma clave de otro usuario u otra
  operación: 409.
- Eliminada la recuperación heurística (habitación, fechas, huéspedes, timestamps). La recuperación usa solo
  la clave, por lo que el desfase de relojes entre servidores no influye.
- Recuperación de EXECUTING: al pulsar de nuevo (EXECUTING o PENDING liberado) el agente consulta la clave y
  marca DONE (`RECOVERED`); además `AiReservationRecovery` (programada, solo con el flag activo) revisa cada
  60 s las acciones EXECUTING con más de 2 min: DONE si la clave existe, PENDING si no (nunca escribe en SQL).
- Índice nuevo en el plan de MongoDB: `status_executing_at` (barrido).
- Sin cambios en autenticación (JWT USER + cookie + Origin), confirmación explícita, revalidación ni flag
  (`AI_RESERVATION_WRITES_ENABLED=false` por defecto; el barrido tampoco actúa con el flag apagado).
- Pruebas: `AiReservationIdempotencyIntegrationTest` (PostgreSQL real + MongoDB real si
  `ICASTAY_TEST_MONGODB_URI`): caída tras commit SQL antes de MongoDB, reinicio, barrido, caída antes del
  commit, 8 confirmaciones concurrentes, 8 ejecuciones directas con la misma clave, cancelación idempotente,
  rollback de la clave y desfase de relojes (1999/2100 frente a reloj de aplicación 2030).
  `MongoAiReservationActionStoreIntegrationTest` (MongoDB 9.0 aislado en 127.0.0.1:27028): `findAndModify`
  con 16 hilos, aislamiento por propietario/conversación/usuario, transiciones, barrido condicional e índices
  TTL aceptados por el servidor y usados por la consulta. `ReservationAgentRulesTest` amplía los casos.
- Pendiente de despliegue: aplicar V5 en producción (Flyway al arrancar) y crear en Atlas los índices de
  `AiAgentIndexes` antes de activar el flag.

## 04.4.4 — Reserva interactiva desde tarjetas de disponibilidad

Objetivo: reservar desde las tarjetas de disponibilidad del chat sin escribir otro mensaje, reutilizando la
tarjeta de confirmación y la ejecución de 04.3/04.4.3. La reserva por lenguaje natural se mantiene igual.

- **Datos reales:** `AiCatalogData.Room` incluye `id` (UUID de la habitación). El frontend lo acepta solo como
  UUID y opcional (tarjetas antiguas siguen siendo válidas, pero sin botón).
- **Botón «Reservar»:** por habitación, solo si la consulta tiene fechas y huéspedes, el hotel está
  `AVAILABLE` y la habitación tiene `id`. Con sesión `USER` envía `hotelId`, `roomId`, `checkIn`, `checkOut` y
  `guests` de la tarjeta; sin ella muestra «Inicia sesión para reservar» con `returnUrl` a la ficha del hotel y
  la misma estancia (contrato `bookingReturn` existente). `HOTEL_ADMIN`/`SUPER_ADMIN` tampoco ven el botón.
- **Endpoint nuevo (imprescindible: el contexto solo conoce ids verificados en la misma petición):**
  `POST /api/v1/ai/actions/prepare`, JWT `USER` (SecurityConfig), cookie de sesión IA firmada y Origin
  (`AiCookieCsrfFilter`), cuerpo estricto (`AiRoomSelection`: 5 campos, sin coerciones). Responde como un turno
  de chat (`AiChatResponse`), `Cache-Control: no-store`, sin historial (datos personales).
- **Flujo:** `AiChatService.agentStep` carga el contexto de la conversación con la misma protección entre
  cuentas, ejecuta `AiReservationAgent.prepareFromCard` y guarda el contexto (un «sí» escrito después remite al
  botón). Sin llamada al modelo (0 tokens de Groq). `AiToolSession.quoteCardRoom` comprueba que el hotel está
  ACTIVE y cotiza con `calculate_price` filtrando las habitaciones disponibles del hotel por ese `id`: otra
  habitación, una de otro hotel o una ocupada nunca se cotiza ni se sustituye. La tarjeta se construye con el
  mismo código que `prepareBooking` (TTL 10 min, sustituye a la anterior, sin escritura).
- **Disponibilidad obsoleta:** sin cotización, responde «ya no está disponible… o los datos vencieron», consulta
  de nuevo la disponibilidad del hotel y devuelve tarjetas actualizadas (texto visible, no plegado) y enlace al
  hotel. Hotel inactivo o fechas pasadas: mensaje sin tarjeta.
- **Flag:** con `AI_RESERVATION_WRITES_ENABLED=false` el endpoint explica que aún no está habilitado y enlaza al
  hotel, sin consultar el catálogo ni guardar acciones. Confirmar sigue exigiendo el botón de la tarjeta, la
  revalidación de precio/disponibilidad y la clave persistente de 04.4.3.
- **Clics duplicados:** mientras hay una respuesta pendiente todos los «Reservar» quedan deshabilitados
  (`aria-busy` y «Preparando…» en el pulsado); el reintento repite la preparación, nunca envía texto al chat.
- **Accesibilidad y diseño:** botones de 44 px con nombre accesible («Reservar habitación N en Hotel»), foco
  visible, colores Frontend 3.0 (`--ica-green`, `--ica-gold`) y rejilla de habitaciones existente (responsive).
- **Pruebas:** backend `AiCardBookingTest` (14: habitación exacta sin sustitución, sin modelo ni escrituras,
  contexto compartido con el chat, confirmación con clave, sustitución de tarjetas, habitación ajena u ocupada,
  fechas pasadas, hotel inactivo, roles, flag, cuerpo estricto, controlador y Origin) y 401 anónimo en
  `AiChatEndpointTest`. Frontend `ai-chat-card-booking.spec.ts` (5: cuerpo con ids reales, una sola petición,
  tarjeta de confirmación, obsolescencia, reintento, login con `returnUrl`, validación del `id`).
- **Validación ejecutada (2026-12-06):** backend 617 pruebas, 0 fallos, 17 omitidas (MongoDB real sin
  `ICASTAY_TEST_MONGODB_URI`); frontend 558 pruebas (1 fallo por tiempo en `my-reservations.spec.ts` con el
  backend en paralelo; 25/25 en solitario); `ng build` correcto con el aviso de presupuesto inicial ya existente
  (573,9 kB → 578,7 kB).
- **Pendiente:** QA manual en navegador con el flag activo; no hay despliegue.
