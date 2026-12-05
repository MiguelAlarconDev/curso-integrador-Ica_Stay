import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideArrowRight, LucideBedDouble, LucideCalendarDays, LucideInfo, LucideStore } from '@lucide/angular';

/** Hotel admin landing: real shortcuts only; no metrics endpoint exists for HOTEL_ADMIN yet. */
@Component({
  selector: 'app-admin-overview',
  imports: [RouterLink, LucideArrowRight, LucideBedDouble, LucideCalendarDays, LucideInfo, LucideStore],
  template: `
    <section aria-labelledby="welcome-title">
      <span class="eyebrow">Tu espacio de administración</span>
      <h2 id="welcome-title">Bienvenido a tu hotel.</h2>
      <p class="intro">Un lugar para acompañar cada estancia. Desde aquí podrás organizar tu hotel, sus habitaciones y sus reservas.</p>
      <div class="shortcuts">
        @for (item of shortcuts; track item.path) {
          <article class="shortcut">
            <span class="icon" aria-hidden="true">
              @switch (item.icon) { @case ('hotel') { <svg lucideStore [size]="18" /> } @case ('rooms') { <svg lucideBedDouble [size]="18" /> } @default { <svg lucideCalendarDays [size]="18" /> } }
            </span>
            <h3>{{ item.title }}</h3>
            <p>{{ item.text }}</p>
            <a class="btn btn-outline btn-sm" [routerLink]="item.path">{{ item.action }}<svg lucideArrowRight [size]="14" aria-hidden="true" /></a>
          </article>
        }
      </div>
      <p class="note"><svg lucideInfo [size]="16" aria-hidden="true" />Las métricas del hotel se mostrarán cuando exista un servicio que las proporcione.</p>
    </section>
  `,
  styles: `
    h2 { margin: 0; font-size: var(--ds-text-2xl); color: var(--ds-color-text); }
    .intro { max-width: 58ch; margin: var(--ds-space-2) 0 0; color: var(--ds-color-text-muted); }
    .shortcuts { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 240px), 1fr)); gap: var(--ds-space-4); margin-top: var(--ds-space-6); }
    .shortcut { display: flex; flex-direction: column; gap: var(--ds-space-2); padding: var(--ds-space-5); background: var(--ds-color-surface);
      border: 1px solid var(--ds-color-border); border-radius: var(--ds-radius-md); transition: border-color var(--ds-duration-fast) var(--ds-ease); }
    .shortcut:hover, .shortcut:focus-within { border-color: var(--ds-color-border-strong); }
    .shortcut .btn { margin-top: auto; align-self: flex-start; }
    .icon { display: grid; place-items: center; width: 36px; height: 36px; border-radius: var(--ds-radius-sm); background: var(--ds-color-primary-soft); color: var(--ds-color-primary); }
    h3 { margin: var(--ds-space-1) 0 0; font-size: var(--ds-text-md); color: var(--ds-color-text); overflow-wrap: anywhere; }
    .shortcut p { margin: 0 0 var(--ds-space-2); color: var(--ds-color-text-muted); font-size: var(--ds-text-sm); }
    .note { display: flex; align-items: center; gap: var(--ds-space-2); margin-top: var(--ds-space-6); color: var(--ds-color-text-muted); font-size: var(--ds-text-xs); }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class Overview {
  protected readonly shortcuts = [
    { path: '/admin/hotel/profile', icon: 'hotel', title: 'Mi hotel', text: 'Actualiza nombre, descripción, dirección y fotografías.', action: 'Editar perfil' },
    { path: '/admin/hotel/rooms', icon: 'rooms', title: 'Habitaciones', text: 'Crea, edita, activa o desactiva habitaciones y sus galerías.', action: 'Gestionar habitaciones' },
    { path: '/admin/hotel/reservations', icon: 'reservations', title: 'Reservas', text: 'Consulta y filtra las reservas recibidas por tu hotel.', action: 'Ver reservas' },
  ];
}
