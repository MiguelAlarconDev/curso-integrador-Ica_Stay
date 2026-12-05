import { ChangeDetectionStrategy, Component, input, signal } from '@angular/core';

/**
 * Eye button that shows or hides the password of a sibling input. Place both inside `.password-field`
 * (styles.css). The password starts hidden; the button only changes the input's `type`.
 */
@Component({
  selector: 'app-password-toggle',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button type="button" class="password-toggle" [attr.aria-controls]="target().id || null" [attr.aria-pressed]="visible()"
      [attr.aria-label]="visible() ? 'Ocultar contraseña' : 'Mostrar contraseña'" [title]="visible() ? 'Ocultar contraseña' : 'Mostrar contraseña'"
      (click)="toggle()">
      <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
        <path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z"/><circle cx="12" cy="12" r="3"/>
        @if (visible()) { <path d="M4 4l16 16"/> }
      </svg>
    </button>`,
  styles: `
    :host { position: absolute; top: 50%; right: 4px; transform: translateY(-50%); display: flex; }
    .password-toggle { display: grid; place-items: center; width: 40px; height: 40px; padding: 0; border: 0; border-radius: var(--radius-md, 8px);
      background: transparent; color: var(--ica-green); cursor: pointer; transition: background-color var(--transition, .18s ease); }
    .password-toggle:hover { background: var(--ica-cream); }
    .password-toggle:focus-visible { outline: 3px solid var(--ica-gold); outline-offset: -2px; }
    svg { width: 20px; height: 20px; fill: none; stroke: currentColor; stroke-width: 2; stroke-linecap: round; stroke-linejoin: round; }
    @media (prefers-reduced-motion: reduce) { .password-toggle { transition: none; } }
  `,
})
export class PasswordToggle {
  readonly target = input.required<HTMLInputElement>();
  protected readonly visible = signal(false);

  protected toggle(): void {
    this.visible.update(value => !value);
    this.target().type = this.visible() ? 'text' : 'password';
  }
}
