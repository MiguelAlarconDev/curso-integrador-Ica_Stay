import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { PasswordToggle } from './password-toggle';

@Component({
  imports: [PasswordToggle],
  template: `<label for="secret">Contraseña</label><div class="password-field"><input #secret id="secret" type="password" value="Clave123"><app-password-toggle [target]="secret" /></div>`,
})
class Host {}

describe('PasswordToggle (FIX-05)', () => {
  it('starts hidden and toggles visibility with an accessible, keyboard-reachable button', () => {
    const fixture = TestBed.createComponent(Host); fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    const input = page.querySelector('input')!;
    const button = page.querySelector<HTMLButtonElement>('button.password-toggle')!;
    expect(input.type).toBe('password');
    expect(button.type).toBe('button');
    expect(button.getAttribute('aria-controls')).toBe('secret');
    expect(button.getAttribute('aria-pressed')).toBe('false');
    expect(button.getAttribute('aria-label')).toBe('Mostrar contraseña');
    expect(button.querySelector('svg')!.getAttribute('aria-hidden')).toBe('true');
    button.click(); fixture.detectChanges();
    expect(input.type).toBe('text'); expect(input.value).toBe('Clave123');
    expect(button.getAttribute('aria-pressed')).toBe('true'); expect(button.getAttribute('aria-label')).toBe('Ocultar contraseña');
    button.click(); fixture.detectChanges();
    expect(input.type).toBe('password'); expect(button.getAttribute('aria-label')).toBe('Mostrar contraseña');
  });
});
