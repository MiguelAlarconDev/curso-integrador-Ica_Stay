import { ChangeDetectionStrategy, Component, input } from '@angular/core';

export type DsBadgeTone = 'neutral' | 'primary' | 'success' | 'warning' | 'danger' | 'info';

/** DS 3.0 status badge. Text carries the meaning; colour only reinforces it (WCAG 1.4.1). */
@Component({
  selector: 'ds-badge',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'ds-badge', '[class]': "'ds-badge--' + tone()" },
  template: `<ng-content />`,
  styles: `
    :host { display: inline-flex; align-items: center; gap: var(--ds-space-1); padding: 2px var(--ds-space-3); border: 1px solid var(--ds-color-border);
      border-radius: var(--ds-radius-pill); background: var(--ds-color-surface-muted); color: var(--ds-color-text);
      font: var(--ds-weight-semibold) var(--ds-text-xs)/1.5 var(--ds-font-sans); letter-spacing: .02em; white-space: nowrap; }
    :host(.ds-badge--primary) { background: var(--ds-color-primary-soft); border-color: #B8CEC5; color: var(--ds-color-primary); }
    :host(.ds-badge--success) { background: var(--ds-color-success-bg); border-color: var(--ds-color-success-border); color: var(--ds-color-success); }
    :host(.ds-badge--warning) { background: var(--ds-color-warning-bg); border-color: var(--ds-color-warning-border); color: var(--ds-color-warning); }
    :host(.ds-badge--danger) { background: var(--ds-color-danger-bg); border-color: var(--ds-color-danger-border); color: var(--ds-color-danger); }
    :host(.ds-badge--info) { background: var(--ds-color-info-bg); border-color: var(--ds-color-info-border); color: var(--ds-color-info); }
  `,
})
export class DsBadge {
  readonly tone = input<DsBadgeTone>('neutral');
}
