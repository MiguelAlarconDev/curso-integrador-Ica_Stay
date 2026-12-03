# IA-07.3 — Sesiones IA en producción

**Estado:** en revisión. **Actualizado:** 2026-12-02. **Responsable:** por asignar.

## Objetivo y contrato

Sesiones anónimas persistentes sin cookies de terceros. El navegador llama a
`https://icastay-frontend.vercel.app/api/v1/ai/*`; Vercel reenvía al mismo path en
`https://icastay-backend.onrender.com`. Se conservan firma, historial, endpoints,
proveedores y controles de seguridad. No requiere login.

`AI_API_BASE_URL` usa `aiApiBaseUrl=''` en producción. En desarrollo, null hereda
API_BASE_URL (`http://localhost:8080`). La API general y su autenticación no cambian.
Ambas peticiones IA mantienen withCredentials. El interceptor existente no añade
JWT a las peticiones al origen del frontend, distinto del API_BASE_URL de Render.

## Configuración para el despliegue posterior

El proyecto Vercel debe tener **Root Directory: frontend**, build `npm run build`
y salida `dist/frontend/browser`. `frontend/vercel.json` se carga desde esa raíz.
No había vercel.json versionado; verificar que la configuración del dashboard no
contradiga estas rutas. El rewrite específico va antes del fallback `/index.html`.
Solo el prefijo `/api/v1/ai/` se reenvía; ningún otro endpoint se proxifica.
El destino es fijo: el usuario no puede seleccionar un host de proxy.

En Render mantener:

- `CORS_ALLOWED_ORIGIN=https://icastay-frontend.vercel.app`, sin slash final.
- `AI_SESSION_COOKIE_SECURE=true`.
- `AI_SESSION_SIGNING_KEY`: Base64URL de al menos 32 bytes aleatorios, estable
  entre reinicios y común a todas las instancias, suministrada como secreto.

No se incluyen valores de claves ni se modifican variables remotas. Rotar la clave
invalida cookies previas. En localhost se conserva la configuración local existente.

## Compatibilidad y seguridad

AiSessionService emite HttpOnly, Secure, SameSite=Lax, Path=/api/v1/ai,
Max-Age=2592000 y **sin Domain**. Si Vercel transmite Set-Cookie sin alterarlo, el
navegador lo asocia al host Vercel que respondió; la cookie vuelve al proxy y Render
valida la firma. No se cambia a SameSite=None ni se expone la cookie a JavaScript.

El POST JSON del navegador conserva Origin del frontend y Sec-Fetch-Site=same-origin;
el proxy debe preservar ambos. AiCookieCsrfFilter sigue exigiendo Origin exacto en
POST con cookies/Fetch Metadata, rechaza cross-site y orígenes ausentes, null,
múltiples o distintos según sus reglas actuales. El GET same-origin puede omitir
Origin y sigue permitido. CORS del backend conserva credenciales solo en las dos
rutas IA exactas y el origen configurado. No se confía en X-Forwarded-Origin ni se
inyecta un Origin fijo desde Vercel: eso ocultaría solicitudes hostiles.

El proxy y el backend devuelven no-store para IA. No activar caché CDN, rewrite
caching ni reglas que compartan respuestas/Set-Cookie entre visitantes.

## Límites y validación real pendiente

La configuración local y MockMvc no demuestran el comportamiento efectivo de los
headers en Vercel/Render. Si se pierde Origin, Cookie o Set-Cookie, o se altera
Sec-Fetch-Site, **detener la validación e investigar el proxy**; no retirar CSRF ni
relajar SameSite. No se afirma validación de producción ni se despliega en esta etapa.

Vercel documenta un máximo de 120 s para requests a destinos externos. Angular
mantiene 70 s para chat y 10 s para historial; IA conserva su timeout configurado
(60 s por defecto). Arranque en frío de Render, TLS y transporte consumen tiempo
adicional: la petición puede fallar antes por el cliente. Una cancelación del
navegador no garantiza cancelación inmediata a través del proxy. No hay reintentos
automáticos ni cambios de límites.

Las cookies existentes del host Render no migran al host Vercel: la primera visita
por proxy crea una sesión nueva. Los previews Vercel tienen otro origen y no están
autorizados; probar en el dominio exacto configurado. Una restricción del navegador
contra todo almacenamiento, borrado de cookies o ventana privada sigue impidiendo
persistencia entre sesiones, aunque ya no se dependa de cookies de terceros.

Tras autorizar un despliegue:

1. Comprobar que el proyecto carga el vercel.json y el build de producción.
2. Abrir el dominio frontend con cookies de terceros bloqueadas. Enviar una pregunta
   sintética sin datos sensibles. Network debe mostrar POST relativo bajo el dominio
   Vercel, JSON de Render, sin redirect ni HTML del fallback.
3. Comprobar Origin exacto, Sec-Fetch-Site=same-origin y ausencia de Authorization
   en la solicitud IA. No copiar valores de cookies ni claves en capturas/logs.
4. Verificar Set-Cookie y almacenamiento bajo Vercel con los atributos anteriores;
   siguiente POST/GET debe llevar la cookie. Enviar otro mensaje, recargar y comprobar
   historial. Esperar STORED antes de una lectura inmediata: se guarda tras el flush.
5. En un segundo navegador comprobar aislamiento. Tras reiniciar el backend con la
   misma clave, la primera sesión debe continuar vigente.
6. Comprobar que una navegación SPA profunda funciona y que errores de rutas IA no
   se convierten en index.html. Confirmar que hoteles/login siguen llamando a Render.
7. Verificar rechazo 403 de POST sintético con Origin incorrecto o Fetch Metadata
   cross-site a través del proxy; no reproducir cookies reales. Ante timeout, verificar
   códigos y cabeceras, sin repetir automáticamente una solicitud completada.

## Criterios de aceptación

- URLs relativas solo para IA en producción; localhost conserva su base absoluta.
- Cookie host-only firmada y controles CSRF/CORS conservados sin excepciones.
- Rewrite específico anterior al fallback, destino/path fijo, consultas preservadas.
- Regresión backend/frontend, build y revisión del diff; validación remota pendiente.

Fuentes: [rewrites de Vercel](https://vercel.com/docs/routing/rewrites),
[límites del proxy](https://vercel.com/docs/limits#proxied-request-timeout).

## Validación ejecutada — 2026-12-02

- `npm test -- --watch=false`: 469 pruebas aprobadas, 32 archivos.
- `npm run test:proxy`: 2 checks del contrato estático de vercel.json aprobados;
  no ejecutan ni simulan la infraestructura de Vercel.
- Backend: `mvn -f backend/pom.xml -Dtest=Ai*Test,Ollama*Test,Groq*Test,JwtAuthenticationFilterTest,JwtTokenServiceTest test`:
  213 aprobadas y 12 integraciones omitidas, cero fallos/errores.
- `npm run build`, `mvn -f backend/pom.xml -DskipTests compile` y
  `git diff --check`: correctos. No hay script ni target de lint configurado.

La revisión automática bloqueó el comando de arranque de las bases locales de
prueba con «blocked by policy», sin detallar causa. Se ejecutó la regresión sin
esas bases; no se reintentó su arranque ni se conectó a producción. Las pruebas
MockMvc comprueban la cadena de seguridad con cabeceras esperadas del proxy,
cookies firmadas, reutilización e intentos CSRF; no prueban el transporte remoto.
Sin despliegue, commit ni push.
