import { ChangeDetectionStrategy, Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import { SiteHeader } from '../../shared/site-header/site-header';
import { SuperadminNav } from './superadmin-nav';

/**
 * Frontend 3.0 (03.4): parent layout for every SUPER_ADMIN route. It owns the shared site header and the
 * side navigation that each page used to repeat; pages keep their own <main id="contenido">.
 * `.ds-admin` applies the admin surface (src/styles/admin.css).
 */
@Component({
  selector: 'app-superadmin-layout',
  imports: [RouterOutlet, SiteHeader, SuperadminNav],
  template: `
    <app-site-header />
    <div class="sa-shell ds-admin">
      <aside class="sa-sidebar" aria-label="Panel SUPER_ADMIN"><app-superadmin-nav /></aside>
      <div class="sa-workspace"><router-outlet /></div>
    </div>`,
  styles: `
    :host { display: block; min-height: 100vh; background: var(--ds-color-bg); }
    .sa-shell { display: grid; grid-template-columns: 232px minmax(0, 1fr); min-height: calc(100vh - 72px); }
    .sa-sidebar { position: sticky; top: 0; align-self: start; height: calc(100vh - 72px); overflow-y: auto; padding: var(--ds-space-5) var(--ds-space-3);
      background: var(--ds-color-surface); border-right: 1px solid var(--ds-color-border); }
    .sa-workspace { min-width: 0; padding: 0 clamp(var(--ds-space-4), 3vw, var(--ds-space-10)); }
    @media (max-width: 860px) {
      .sa-shell { grid-template-columns: minmax(0, 1fr); min-height: 0; }
      .sa-sidebar { position: static; height: auto; padding: var(--ds-space-2) var(--ds-space-3); border-right: 0; border-bottom: 1px solid var(--ds-color-border); }
    }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SuperadminLayout {}
