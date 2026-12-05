import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** DS 3.0 decorative placeholder. Always aria-hidden: pair it with a visible or sr-only status text. */
@Component({
  selector: 'ds-skeleton',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { 'aria-hidden': 'true', '[class.ds-skeleton--text]': "shape() === 'text'", '[class.ds-skeleton--circle]': "shape() === 'circle'",
    '[style.width]': 'width()', '[style.height]': 'height()', '[style.aspect-ratio]': 'ratio()' },
  template: '',
  styles: `
    :host { display: block; min-height: 1rem; border-radius: var(--ds-radius-md);
      background: linear-gradient(100deg, var(--ds-color-surface-muted) 30%, var(--ds-color-surface) 50%, var(--ds-color-surface-muted) 70%);
      background-size: 220% 100%; animation: ds-shimmer 1.4s linear infinite; }
    :host(.ds-skeleton--text) { height: .9em; border-radius: var(--ds-radius-sm); }
    :host(.ds-skeleton--circle) { border-radius: 50%; }
    @keyframes ds-shimmer { to { background-position: -220% 0; } }
    @media (prefers-reduced-motion: reduce) { :host { animation: none; } }
  `,
})
export class DsSkeleton {
  readonly shape = input<'block' | 'text' | 'circle'>('block');
  readonly width = input<string | null>(null);
  readonly height = input<string | null>(null);
  readonly ratio = input<string | null>(null);
}
