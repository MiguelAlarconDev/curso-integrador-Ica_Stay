import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from '../../app.routes';

describe('Not found route (Frontend 3.0)', () => {
  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()] });
  });

  it('renders an accessible 404 with real exits for unknown URLs', async () => {
    const harness = await RouterTestingHarness.create('/ruta/que-no-existe');
    const page = harness.routeNativeElement!;
    expect(page.querySelector('h1')?.textContent).toBe('Página no encontrada');
    expect(page.querySelector('main#contenido')?.getAttribute('aria-labelledby')).toBe('not-found-title');
    expect(Array.from(page.querySelectorAll('main a')).map(link => link.getAttribute('href'))).toEqual(['/', '/hotels']);
  });

  it('keeps unknown SUPER_ADMIN sub-paths out of the protected layout', async () => {
    const harness = await RouterTestingHarness.create('/superadmin/desconocido');
    expect(harness.routeNativeElement!.querySelector('h1')?.textContent).toBe('Página no encontrada');
    expect(harness.routeNativeElement!.textContent).not.toContain('Panel SUPER_ADMIN');
  });
});
