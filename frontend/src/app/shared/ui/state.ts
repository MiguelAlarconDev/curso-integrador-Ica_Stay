import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { LucideCircleExclamationPoint, LucideInbox, LucideLoaderCircle } from '@lucide/angular';

export type DsStateKind = 'loading' | 'empty' | 'error';

/**
 * DS 3.0 loading / empty / error block. Loading is a polite status, error an assertive alert,
 * empty plain content. Icons are decorative; actions (retry, reset) are projected.
 */
@Component({
  selector: 'ds-state',
  imports: [LucideLoaderCircle, LucideInbox, LucideCircleExclamationPoint],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'ds-state', '[class]': "'ds-state--' + kind()",
    '[attr.role]': "kind() === 'error' ? 'alert' : kind() === 'loading' ? 'status' : null",
    '[attr.aria-live]': "kind() === 'loading' ? 'polite' : null",
  },
  template: `
    <span class="ds-state__icon">
      @switch (kind()) {
        @case ('loading') { <svg lucideLoaderCircle class="ds-state__spinner" [size]="28" aria-hidden="true" /> }
        @case ('error') { <svg lucideCircleExclamationPoint [size]="28" aria-hidden="true" /> }
        @default { <svg lucideInbox [size]="28" aria-hidden="true" /> }
      }
    </span>
    @if (title()) { <p class="ds-state__title">{{ title() }}</p> }
    @if (message()) { <p class="ds-state__message">{{ message() }}</p> }
    <div class="ds-state__actions"><ng-content /></div>
  `,
  styles: `
    :host { display: grid; justify-items: center; gap: var(--ds-space-2); padding: var(--ds-space-8) var(--ds-space-6); text-align: center;
      background: var(--ds-color-surface); border: 1px dashed var(--ds-color-border-strong); border-radius: var(--ds-radius-lg); color: var(--ds-color-text); }
    :host(.ds-state--loading) { border-style: solid; border-color: var(--ds-color-border); }
    :host(.ds-state--error) { background: var(--ds-color-danger-bg); border: 1px solid var(--ds-color-danger-border); color: var(--ds-color-danger); }
    .ds-state__icon { display: grid; place-items: center; width: 52px; height: 52px; border-radius: 50%; background: var(--ds-color-primary-soft); color: var(--ds-color-primary); }
    :host(.ds-state--error) .ds-state__icon { background: var(--ds-color-surface); color: var(--ds-color-danger); }
    .ds-state__title { margin: 0; font: var(--ds-weight-semibold) var(--ds-text-lg)/var(--ds-leading-tight) var(--ds-font-display); }
    .ds-state__message { margin: 0; max-width: 52ch; font-size: var(--ds-text-sm); line-height: var(--ds-leading-normal); color: inherit; }
    :host(:not(.ds-state--error)) .ds-state__message { color: var(--ds-color-text-muted); }
    .ds-state__actions { display: flex; flex-wrap: wrap; justify-content: center; gap: var(--ds-space-2); }
    .ds-state__actions:empty { display: none; }
    .ds-state__spinner { animation: ds-spin 1s linear infinite; }
    @keyframes ds-spin { to { transform: rotate(360deg); } }
    @media (prefers-reduced-motion: reduce) { .ds-state__spinner { animation: none; } }
  `,
})
export class DsState {
  readonly kind = input<DsStateKind>('empty');
  readonly title = input('');
  readonly message = input('');
}
