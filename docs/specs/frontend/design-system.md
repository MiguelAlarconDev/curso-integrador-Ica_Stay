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
