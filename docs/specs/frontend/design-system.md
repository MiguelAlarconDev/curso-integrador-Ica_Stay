# Frontend 3.0 · 03.1 — Fundamentos del Design System (2026-12-04)

## Dependencias (verificadas, sin `--force` ni `--legacy-peer-deps`)
- `@angular/cdk` y `@angular/material` **22.3.2** (exactas): sus peers son `@angular/* ^22 || ^23`
  y `rxjs ^7.4`, compatibles con Angular 22.2.1 y RxJS 7.8.2.
- `@lucide/angular` **1.87.0** (exacta): peers `@angular/core|common >=17`. Sus componentes son
  standalone, con signals y `aria-hidden` automático.
- El tema se escribe en SCSS con el `sass` que ya incluye `@angular/build`: no se añade dependencia.

## Tokens (`src/styles/tokens.css`, prefijo `--ds-`)
- Paleta de marca: oasis `#234E42`, arena `#D4A373`, marfil `#FAF7F2`, carbón `#26332F`.
  Los componentes usan roles semánticos (`--ds-color-primary`, `-text-muted`, `-accent-text`, `-border-strong`,
  estados `success|warning|danger|info` con texto, fondo y borde), además de tipografía, espaciado (escala
  de 4 px), radios, sombras, foco (`--ds-focus-ring`), opacidad de deshabilitado y movimiento (en 0 con
  `prefers-reduced-motion`).
- Contraste comprobado: texto 12.3:1, texto atenuado 5.9:1, blanco sobre primario 9.4:1, estados ≥6.3:1 y
  `accent-text` 5.5:1. El arena (2.1:1) es solo decorativo; nunca va en texto. `border-strong` 3.9:1 para
  los contornos de controles (WCAG 1.4.11).
- Tipografías: Inter (texto) y Plus Jakarta Sans (títulos), cargadas desde Google Fonts con
  `display=swap` y alternativas del sistema.

## Tema Material (`src/styles/material-theme.scss`)
- `mat.theme()` en `html` genera todos los `--mat-sys-*`, y `mat.theme-overrides` fija los roles de marca.
  Así los componentes Material y los overlays CDK (diálogos, menús, tooltips, snackbars) que cuelgan de
  `<body>` comparten identidad. `.cdk-overlay-container` hereda la fuente y el color de texto del DS.

## Primitivas (`src/app/shared/ui`)
- `button[dsButton]`, `a[dsButton]`: atributo sobre el elemento nativo, que conserva su semántica y teclado.
  Variantes `primary|secondary|ghost|danger`, tamaños `sm|md` (44/36 px), `loading` (deshabilita,
  `aria-busy`, spinner decorativo) y su propio input `disabled`: un binding de host habría pisado el
  `[disabled]` del template. En `<a>` se traduce a `aria-disabled`, `tabindex=-1` y clic bloqueado.
- `ds-badge`: tonos semánticos; el texto lleva el significado (WCAG 1.4.1).
- `ds-state`: `loading` (`role=status`, polite), `error` (`role=alert`) y `empty`; las acciones se proyectan.
- Todas usan OnPush, `focus-visible` con anillo y `forced-colors`, y respetan `prefers-reduced-motion`.

## Piloto
- `/superadmin/users`: filtros, botones, badges de rol y estado, estados de carga, error y vacío, paginación
  y tabla con tokens. Los estilos se limitan a `.ds-page` para que el resto de pantallas SUPER_ADMIN no cambie.
  Se conservan clases, textos y comportamiento probados.

## Decisiones y límites
- **No** se cambian los alias `--ica-*` a `--ds-*`: el verde de marca cambia (`#103F35` → `#234E42`) y
  el cambio afectaría a todas las pantallas. La consolidación de CSS se hará pantalla a pantalla al migrar.
- **Pruebas y Lucide:** el paquete publica todos los iconos en un único ESM de ~12 MB. En la build de
  pruebas (sin tree-shaking) evaluarlo en cada spec de jsdom hacía expirar el primer test de cada
  archivo. `tsconfig.spec.json` lo mapea a `src/testing/lucide-angular.stub.ts`, que tiene los mismos
  selectores e inputs. Producción usa el paquete real, ya tree-shaken: solo entran los iconos importados.
  Si se añade un icono nuevo, también hay que añadirlo al stub; si no, la compilación de pruebas falla.
- Bundle: el inicial pasa de 397.96 kB a ~411 kB (+13 kB, todo CSS del tema), dentro del aviso de 500 kB.

## 03.2 — Experiencia pública
- **Cabecera/pie:** `app-site-header` tiene un modo público (`[home]` o `[public]`): sticky translúcida,
  menú colapsable ≤1000 px con `aria-controls` e iconos Lucide. Las pantallas admin conservan la cabecera
  por defecto. Pie verde oasis con las mismas anclas.
- **Nueva primitiva `DsSkeleton`** (`shape`, `width`, `height`, `ratio`; siempre `aria-hidden`; respeta
  reduced motion). El texto de carga sigue en un `role="status"` oculto.
- **Rediseño:** home (hero con `srcset` y `fetchpriority`, buscador flotante, destacados reales, estancias
  y destinos con lazy loading), catálogo (tarjetas fotográficas, mismos filtros, estados DS), detalle
  (galería sin cambios, tarjeta "Planifica tu estancia" con el límite real de 4 huéspedes) y disponibilidad
  (tarjetas de habitación con foto, capacidad, precio, badge "Seleccionada" y `aria-pressed`).
- **Sin datos inventados:** no se muestran valoraciones, servicios ni precios que no vengan de la API.
- **Imágenes:** `hero-ica.webp` se recodificó de 1.85 MB a 187 KB, y se añadió `hero-ica-960.webp` (65 KB).
- **Estilos:** se repartieron en varios ficheros por componente para no superar el presupuesto de 4 kB.
- **Stub Lucide:** se añadieron 24 iconos.
- **Pendiente:** el panel de reserva (`app-booking`) aún usa los estilos heredados.
- **Riesgo:** una ejecución de la suite completa se cayó por falta de memoria (OOM de V8). Al repetirla
  con `NODE_OPTIONS=--max-old-space-size=4096` pasó.
- **Validación:** 520/520 pruebas; build sin avisos, con un inicial de 410.82 kB (sin cambios respecto a
  03.1).

## 03.2.1 — Refinamiento visual de hoteles
- **Home:** se elimina el Bento Grid (`.stay-main`). Ahora es una cuadrícula uniforme de 3/2/1 columnas
  (cortes en 1000 y 640 px). Las fotos son 4:3 con `object-fit: cover`. La tarjeta es compacta: nombre,
  ubicación, extracto de 2 líneas y CTA «Ver hotel» con el nombre oculto, solo para lectores de pantalla.
  Al pasar el cursor, la tarjeta se eleva y la foto hace zoom.
- **Catálogo:** tarjeta horizontal con la foto a la izquierda (columna de 200 a 300 px), la información en
  el centro y la CTA `a[dsButton].view-hotel` a la derecha. Por debajo de 760 px pasa a vertical. Los
  filtros, chips, paginación y estados no cambian.
- **Detalle:** la galería sigue siendo la protagonista. El título es más contenido y equilibrado
  (`text-wrap: balance`), el espaciado vertical es mayor y «Sobre el alojamiento» lleva un separador.
- **Habitaciones:** tarjeta horizontal con foto 4:3, una columna central (nombre, descripción, capacidad)
  y `.room-aside` con el precio y la selección. Si la habitación no tiene fotos, la columna de la foto
  desaparece (`:has(.room-photos:empty)`). En móvil, el precio y el botón quedan en una fila. Los estilos
  se separaron en `availability-rooms.css` por el presupuesto de 4 kB.
- `app-booking` no se ha tocado. Validación: 55/55 pruebas afectadas; build sin avisos, con un inicial de
  410.82 kB.

## 03.3 — Autenticación, reservas y pagos
- **Login y registro:** tarjeta dividida con un panel fotográfico (Huacachina) y un formulario minimalista.
  Los campos llevan iconos Lucide (Mail, LockKeyhole, UserRound) y el toggle de contraseña existente. El
  envío usa `DsButton [loading]`; los mensajes de error y éxito usan los tokens de peligro y éxito.
  Ids, validaciones, textos y redirecciones no cambian. Estilos: `login.css` + `auth-form.css`, compartidos
  con el registro.
- **`app-booking`:** deja los estilos heredados (`booking.css` + `booking-states.css`). Resumen de estancia
  con chips (fechas, huéspedes, noches) y desglose precio × noches = total estimado. Tras crear la reserva
  muestra un badge `warning` «Pendiente de pago» y la fila de retención. Confirmación por checkbox, límite
  de 4 huéspedes, errores y enlace a Mis reservas: sin cambios.
- **Pago simulado:** tarjeta de checkout tipo Stripe con resumen (precio por noche guardado, huéspedes,
  total), una cuenta atrás de la retención y estados de procesamiento, éxito, aviso y error. La cuenta atrás
  se calcula con los mismos datos del servidor y el mismo tick de 1 s que ya bloqueaban el pago; es solo
  visual. No tiene campos de tarjeta (lo cubre una prueba). Se mantienen el paso «Pagar (simulación)» y las
  reglas de reintento y verificación.
- **Mis reservas:** tarjetas horizontales con portada del hotel (`app-hotel-cover`, con imagen referencial
  etiquetada si falta), fechas, huéspedes, estado y precio. Hay skeletons de carga y estados DS de error y
  vacío. El detalle muestra la foto y los datos junto al pago, que queda fijo en escritorio.
  `app-reservation-state` usa `ds-badge`: pendiente → `warning`, retención vencida o expirada → `danger`,
  confirmada → `success`, cancelada → `neutral`. Conserva el estado en bruto, p. ej. `(PENDING_PAYMENT)`.
- **Stub Lucide:** se añadieron Mail, LockKeyhole, CreditCard, Timer, CircleCheck, CircleX, Receipt y UserPlus.
- **Pruebas:** las specs de reservas y de pago vacían las peticiones de portada (`/photos`) antes de
  `verify()`. La spec del badge de estado (`superadmin-nav.spec.ts`) comprueba ahora los tonos DS.
- **Validación:** 523/523 pruebas (con `NODE_OPTIONS=--max-old-space-size=4096`); build sin avisos, con un
  inicial de 410.46 kB. **Riesgo de entorno:** con ~1 GB de memoria comprometible libre, algunas ejecuciones
  del build y de la suite fallaron por falta de memoria (OOM). El build pasó con
  `NODE_OPTIONS=--max-old-space-size=900`.
