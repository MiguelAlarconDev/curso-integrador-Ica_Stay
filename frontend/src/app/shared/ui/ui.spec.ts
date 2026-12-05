import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { DsBadge, DsButton, DsState, DsStateKind } from './index';

@Component({
  imports: [DsButton, DsBadge, DsState],
  template: `
    <button dsButton class="custom" type="button" [loading]="loading()" (click)="clicks = clicks + 1">Guardar</button>
    <button dsButton variant="secondary" size="sm" type="button" disabled>Secundario</button>
    <a dsButton variant="ghost" href="/destino" [disabled]="linkDisabled()">Enlace</a>
    <button dsButton class="bound" type="button" [disabled]="boundDisabled()">Ligado</button>
    <ds-badge tone="success">Activo</ds-badge><ds-badge>Neutro</ds-badge>
    <ds-state [kind]="kind()" title="Título" message="Mensaje"><button type="button" class="action">Acción</button></ds-state>
  `,
})
class Host { readonly linkDisabled = signal(false); readonly boundDisabled = signal(true); readonly loading = signal(false); readonly kind = signal<DsStateKind>('loading'); clicks = 0; }

describe('DS 3.0 primitives', () => {
  function setup() {
    const fixture = TestBed.createComponent(Host); fixture.detectChanges();
    return { fixture, page: fixture.nativeElement as HTMLElement, host: fixture.componentInstance };
  }

  it('keeps native button/link semantics, merges author classes and exposes variants', () => {
    const { page } = setup();
    const [primary, secondary] = page.querySelectorAll<HTMLButtonElement>('button[dsButton]');
    expect(primary.classList).toContain('custom');
    expect(primary.className).toContain('ds-button--primary'); expect(primary.className).toContain('ds-button--md');
    expect(secondary.className).toContain('ds-button--secondary'); expect(secondary.className).toContain('ds-button--sm');
    expect(secondary.disabled).toBe(true);
    const link = page.querySelector<HTMLAnchorElement>('a[dsButton]')!;
    expect(link.getAttribute('href')).toBe('/destino'); expect(link.className).toContain('ds-button--ghost');
  });

  it('loading disables the button, sets aria-busy and shows a decorative spinner without hiding the label', () => {
    const { page, fixture, host } = setup();
    const button = page.querySelector<HTMLButtonElement>('button.custom')!;
    expect(button.hasAttribute('aria-busy')).toBe(false); expect(button.querySelector('svg')).toBeNull();
    host.loading.set(true); fixture.detectChanges();
    expect(button.disabled).toBe(true); expect(button.getAttribute('aria-busy')).toBe('true');
    expect(button.querySelector('svg')!.getAttribute('aria-hidden')).toBe('true');
    expect(button.textContent!.trim()).toBe('Guardar');
    button.click(); expect(host.clicks).toBe(0);
    host.loading.set(false); fixture.detectChanges();
    button.click(); expect(host.clicks).toBe(1); expect(button.disabled).toBe(false);
  });

  it('honours template [disabled] bindings on buttons and disables links accessibly', () => {
    const { page, fixture, host } = setup();
    const bound = page.querySelector<HTMLButtonElement>('button.bound')!;
    expect(bound.disabled).toBe(true);
    host.boundDisabled.set(false); fixture.detectChanges(); expect(bound.disabled).toBe(false);
    const link = page.querySelector<HTMLAnchorElement>('a[dsButton]')!;
    expect(link.hasAttribute('aria-disabled')).toBe(false);
    host.linkDisabled.set(true); fixture.detectChanges();
    expect(link.getAttribute('aria-disabled')).toBe('true'); expect(link.getAttribute('tabindex')).toBe('-1');
    const click = new MouseEvent('click', { cancelable: true, bubbles: true }); link.dispatchEvent(click);
    expect(click.defaultPrevented).toBe(true);
  });

  it('badges carry text and a tone class', () => {
    const { page } = setup();
    const [success, neutral] = page.querySelectorAll('ds-badge');
    expect(success.textContent).toBe('Activo'); expect(success.className).toContain('ds-badge--success');
    expect(neutral.className).toContain('ds-badge--neutral');
  });

  it.each([['loading', 'status', 'polite'], ['error', 'alert', null], ['empty', null, null]] as const)(
    'state %s exposes the right live region and projects actions', (kind, role, live) => {
      const { page, fixture, host } = setup();
      host.kind.set(kind); fixture.detectChanges();
      const state = page.querySelector('ds-state')!;
      expect(state.getAttribute('role')).toBe(role); expect(state.getAttribute('aria-live')).toBe(live);
      expect(state.className).toContain('ds-state--' + kind);
      expect(state.textContent).toContain('Título'); expect(state.textContent).toContain('Mensaje');
      expect(state.querySelector('button.action')).not.toBeNull();
      expect([...state.querySelectorAll('svg')].every(svg => svg.getAttribute('aria-hidden') === 'true')).toBe(true);
    });
});
