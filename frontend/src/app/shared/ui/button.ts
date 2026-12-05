import { ChangeDetectionStrategy, Component, ElementRef, booleanAttribute, inject, input } from '@angular/core';
import { LucideLoaderCircle } from '@lucide/angular';

export type DsButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger';

/**
 * DS 3.0 button. Applied to a native <button> or <a> so semantics, keyboard and form behaviour stay native.
 * `loading` disables it, sets aria-busy and shows a decorative spinner; the label stays readable.
 * On <a>, `disabled`/`loading` become aria-disabled, tabindex=-1 and a blocked click.
 */
@Component({
  selector: 'button[dsButton], a[dsButton]',
  imports: [LucideLoaderCircle],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: {
    class: 'ds-button',
    '[class]': "'ds-button--' + variant() + ' ds-button--' + size()",
    '[attr.aria-busy]': 'loading() || null',
    // Own `disabled` input: a host attribute binding would otherwise overwrite the template's [disabled].
    '[attr.disabled]': "isButton && (disabled() || loading()) ? '' : null",
    '[attr.aria-disabled]': "!isButton && (disabled() || loading()) ? 'true' : null",
    '[attr.tabindex]': "!isButton && (disabled() || loading()) ? -1 : null",
    '(click)': 'guard($event)',
  },
  template: `@if (loading()) { <svg lucideLoaderCircle class="ds-button__spinner" [size]="16" aria-hidden="true" /> }<ng-content />`,
  styles: `
    :host { display: inline-flex; align-items: center; justify-content: center; gap: var(--ds-space-2); min-height: 44px; padding: 0 var(--ds-space-5);
      border: 1px solid transparent; border-radius: var(--ds-radius-pill); font: var(--ds-weight-semibold) var(--ds-text-sm)/1.2 var(--ds-font-sans);
      text-decoration: none; white-space: normal; text-align: center; cursor: pointer; -webkit-tap-highlight-color: transparent;
      transition: background-color var(--ds-duration-fast) var(--ds-ease), border-color var(--ds-duration-fast) var(--ds-ease), color var(--ds-duration-fast) var(--ds-ease); }
    :host(.ds-button--sm) { min-height: 36px; padding: 0 var(--ds-space-4); }
    :host(.ds-button--primary) { background: var(--ds-color-primary); color: var(--ds-color-on-primary); }
    :host(.ds-button--primary:hover:not(:disabled)) { background: var(--ds-color-primary-hover); }
    :host(.ds-button--secondary) { background: var(--ds-color-surface); color: var(--ds-color-primary); border-color: var(--ds-color-border-strong); }
    :host(.ds-button--secondary:hover:not(:disabled)) { background: var(--ds-color-primary-soft); border-color: var(--ds-color-primary); }
    :host(.ds-button--ghost) { background: transparent; color: var(--ds-color-primary); }
    :host(.ds-button--ghost:hover:not(:disabled)) { background: var(--ds-color-primary-soft); }
    :host(.ds-button--danger) { background: var(--ds-color-danger); color: var(--ds-color-text-inverse); }
    :host(.ds-button--danger:hover:not(:disabled)) { background: #7E2618; }
    :host(:focus-visible) { outline: none; box-shadow: var(--ds-focus-ring); }
    :host(:disabled), :host([aria-disabled="true"]) { opacity: var(--ds-disabled-opacity); cursor: not-allowed; }
    :host([aria-busy="true"]) { cursor: progress; }
    .ds-button__spinner { flex: none; animation: ds-spin .8s linear infinite; }
    @keyframes ds-spin { to { transform: rotate(360deg); } }
    @media (prefers-reduced-motion: reduce) { .ds-button__spinner { animation: none; } }
    @media (forced-colors: active) { :host { border-color: ButtonText; } }
  `,
})
export class DsButton {
  readonly variant = input<DsButtonVariant>('primary');
  readonly size = input<'sm' | 'md'>('md');
  readonly loading = input(false, { transform: booleanAttribute });
  readonly disabled = input(false, { transform: booleanAttribute });
  protected readonly isButton = inject(ElementRef<HTMLElement>).nativeElement.tagName === 'BUTTON';

  /** Links cannot be natively disabled: swallow activation while disabled or loading. */
  protected guard(event: Event): void {
    if (!this.isButton && (this.disabled() || this.loading())) { event.preventDefault(); event.stopImmediatePropagation(); }
  }
}
