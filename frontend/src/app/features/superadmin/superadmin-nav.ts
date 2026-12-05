import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { LucideHotel, LucideLayoutDashboard, LucideUsers } from '@lucide/angular';

/** Side navigation of the SUPER_ADMIN layout; only implemented routes are listed. */
@Component({
  selector: 'app-superadmin-nav',
  imports: [RouterLink, RouterLinkActive, LucideLayoutDashboard, LucideHotel, LucideUsers],
  template: `
    <nav class="superadmin-nav" aria-label="Secciones de administración">
      <span class="label">Panel SUPER_ADMIN</span>
      @for (link of links; track link.path) {
        <a [routerLink]="link.path" routerLinkActive="active" ariaCurrentWhenActive="page">
          @switch (link.icon) { @case ('dashboard') { <svg lucideLayoutDashboard [size]="18" aria-hidden="true" /> } @case ('hotels') { <svg lucideHotel [size]="18" aria-hidden="true" /> } @default { <svg lucideUsers [size]="18" aria-hidden="true" /> } }
          {{ link.label }}</a>
      }
    </nav>`,
  styles: `
    .superadmin-nav { display: grid; gap: 2px; }
    .label { padding: 0 var(--ds-space-3) var(--ds-space-2); color: var(--ds-color-text-muted); font-size: var(--ds-text-xs); font-weight: var(--ds-weight-semibold); }
    a { display: flex; align-items: center; gap: var(--ds-space-3); min-height: 36px; padding: 0 var(--ds-space-3); border-radius: var(--ds-radius-sm);
      color: var(--ds-color-text-muted); font: var(--ds-weight-medium) var(--ds-text-sm)/1.2 var(--ds-font-sans); text-decoration: none;
      transition: background-color var(--ds-duration-fast) var(--ds-ease), color var(--ds-duration-fast) var(--ds-ease); }
    a:hover { background: var(--ds-color-surface-muted); color: var(--ds-color-text); }
    a.active { background: var(--ds-color-primary-soft); color: var(--ds-color-primary); font-weight: var(--ds-weight-semibold); }
    a:focus-visible { outline: none; box-shadow: var(--ds-focus-ring); }
    @media (max-width: 860px) { .superadmin-nav { grid-template-columns: repeat(3, minmax(0, 1fr)); } .label { grid-column: 1 / -1; padding-top: var(--ds-space-2); } a { justify-content: center; } }
    @media (prefers-reduced-motion: reduce) { a { transition: none; } }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SuperadminNav {
  protected readonly links = [
    { path: '/superadmin/dashboard', label: 'Resumen', icon: 'dashboard' },
    { path: '/superadmin/hotels', label: 'Hoteles', icon: 'hotels' },
    { path: '/superadmin/users', label: 'Usuarios', icon: 'users' },
  ];
}
