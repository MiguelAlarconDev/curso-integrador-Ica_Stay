import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterLink } from '@angular/router';
import { LucideHotel, LucideHouse, LucideSearchX } from '@lucide/angular';
import { SiteHeader } from '../../shared/site-header/site-header';
import { SiteFooter } from '../../shared/site-footer/site-footer';
import { DsButton } from '../../shared/ui';

/** Frontend 3.0 (03.4): accessible 404 for unknown URLs; it only offers routes that exist. */
@Component({
  selector: 'app-not-found',
  imports: [RouterLink, SiteHeader, SiteFooter, DsButton, LucideSearchX, LucideHouse, LucideHotel],
  template: `
    <app-site-header [public]="true" />
    <main id="contenido" tabindex="-1" class="not-found" aria-labelledby="not-found-title">
      <div class="container card">
        <span class="icon" aria-hidden="true"><svg lucideSearchX [size]="28" /></span>
        <p class="code">Error 404</p>
        <h1 id="not-found-title">Página no encontrada</h1>
        <p class="lead">La dirección que abriste no existe o ya no está disponible. Revisa el enlace o sigue explorando Ica Stay.</p>
        <div class="actions">
          <a dsButton routerLink="/"><svg lucideHouse [size]="18" aria-hidden="true" />Ir al inicio</a>
          <a dsButton variant="secondary" routerLink="/hotels"><svg lucideHotel [size]="18" aria-hidden="true" />Ver hoteles</a>
        </div>
      </div>
    </main>
    <app-site-footer />`,
  styles: `
    :host { display: block; font-family: var(--ds-font-sans); color: var(--ds-color-text); }
    .not-found { display: grid; place-items: center; min-height: 60vh; padding: var(--ds-space-12) 0;
      background: radial-gradient(120% 120% at 50% 0%, var(--ds-color-accent-soft), var(--ds-color-bg) 60%); }
    .not-found:focus { outline: none; }
    .card { max-width: 560px; text-align: center; }
    .icon { display: inline-grid; place-items: center; width: 64px; height: 64px; border-radius: 50%; background: var(--ds-color-primary-soft); color: var(--ds-color-primary); }
    .code { margin: var(--ds-space-4) 0 0; color: var(--ds-color-accent-text); font-size: var(--ds-text-xs); font-weight: var(--ds-weight-semibold); letter-spacing: .14em; text-transform: uppercase; }
    h1 { margin: var(--ds-space-2) 0; font: var(--ds-weight-bold) clamp(2rem, 5vw, 3rem)/1.1 var(--ds-font-display); letter-spacing: -.03em; }
    .lead { margin: 0 auto; max-width: 46ch; color: var(--ds-color-text-muted); }
    .actions { display: flex; flex-wrap: wrap; justify-content: center; gap: var(--ds-space-3); margin-top: var(--ds-space-8); }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NotFound {}
