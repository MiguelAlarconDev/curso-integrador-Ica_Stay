import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AiAgentCards } from './ai-agent-cards';
import { AiChatService } from '../../core/services/ai-chat.service';
import { AuthService } from '../../core/services/auth.service';
import { API_BASE_URL } from '../../core/api.config';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { readAiAction, readAiLinks } from '../../core/models/ai-agent-validation';
import { AiActionCard } from '../../core/models/ai-chat';

const base = 'https://api.example.test';
const ID = '11111111-1111-4111-8111-111111111111';
const RESERVATION = '22222222-2222-4222-8222-222222222222';
const card: AiActionCard = { id: ID, type: 'CREATE', hotelName: 'Oasis', roomNumber: '101', checkIn: '2030-01-02',
  checkOut: '2030-01-04', guests: 4, nights: 2, pricePerNight: '150.00', total: '300.00', currency: 'PEN', expiresAt: '2030-01-02T01:10:00Z' };

describe('AiAgentCards', () => {
  const auth = { token: () => 'guest-token', hasRole: (role: string) => role === 'USER', logout: vi.fn() };
  beforeEach(() => {
    auth.logout.mockClear();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(withInterceptors([authInterceptor])),
      provideHttpClientTesting(), { provide: API_BASE_URL, useValue: base }, { provide: AuthService, useValue: auth }] });
  });
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  function render(action: AiActionCard = card) {
    const fixture = TestBed.createComponent(AiAgentCards);
    fixture.componentRef.setInput('action', action);
    fixture.detectChanges();
    return fixture;
  }

  it('shows the exact operation and confirms once with JWT and cookie, then links to payment', async () => {
    const fixture = render();
    const page = fixture.nativeElement as HTMLElement;
    for (const text of ['Oasis', '101', '2030-01-02 → 2030-01-04 (2 noches)', '4', '300.00 PEN']) expect(page.textContent).toContain(text);
    const button = page.querySelector<HTMLButtonElement>('button.confirm')!;
    button.click(); button.click();
    fixture.detectChanges();
    const request = TestBed.inject(HttpTestingController).expectOne(`${base}/api/v1/ai/actions/${ID}/confirm`);
    expect(request.request.method).toBe('POST');
    expect(request.request.withCredentials).toBe(true);
    expect(request.request.headers.get('Authorization')).toBe('Bearer guest-token');
    request.flush({ status: 'DONE', message: 'Reserva creada y pendiente de pago.', reservationId: RESERVATION,
      links: [{ label: 'Ir al pago', path: `/my-reservations/${RESERVATION}` }, { label: 'Externo', path: 'https://evil.example' }] });
    fixture.detectChanges(); await fixture.whenStable();
    expect(page.textContent).toContain('Reserva creada');
    expect(page.querySelector('button.confirm')).toBeNull();
    const links = Array.from(page.querySelectorAll('nav a')).map(link => link.getAttribute('href'));
    expect(links).toEqual([`/my-reservations/${RESERVATION}`]);
  });

  it('shows business conflicts such as a changed price and never logs out on 401', () => {
    const fixture = render();
    (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('button.confirm')!.click();
    TestBed.inject(HttpTestingController).expectOne(`${base}/api/v1/ai/actions/${ID}/confirm`)
      .flush({ status: 'PRICE_CHANGED', message: 'El precio cambió desde que preparé la tarjeta.', links: [] },
        { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('El precio cambió');

    const second = render({ ...card, id: '33333333-3333-4333-8333-333333333333' });
    (second.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('button.confirm')!.click();
    TestBed.inject(HttpTestingController).expectOne(`${base}/api/v1/ai/actions/33333333-3333-4333-8333-333333333333/confirm`)
      .flush({}, { status: 401, statusText: 'Unauthorized' });
    second.detectChanges();
    expect((second.nativeElement as HTMLElement).textContent).toContain('Inicia sesión');
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('rejects malformed cards and links outside the allowlist', () => {
    expect(readAiAction(card)).toEqual(card);
    expect(readAiAction({ ...card, guests: 9 })).toBeUndefined();
    expect(readAiAction({ ...card, total: '300 PEN' })).toBeUndefined();
    expect(readAiAction({ ...card, type: 'CANCEL' })).toBeUndefined();
    expect(readAiLinks([{ label: 'x', path: '/admin/hotel' }, { label: 'y', path: '//evil.example' }, { label: 'Mis reservas', path: '/my-reservations' }]))
      .toEqual([{ label: 'Mis reservas', path: '/my-reservations' }]);
  });
});

describe('AiChatService identity on the public chat', () => {
  it('sends the JWT only for guest accounts and shows Retry-After on 429', () => {
    const auth = { token: () => 'admin-token', hasRole: (role: string) => role === 'HOTEL_ADMIN', logout: vi.fn() };
    TestBed.configureTestingModule({ providers: [provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
      { provide: API_BASE_URL, useValue: base }, { provide: AuthService, useValue: auth }] });
    let error = '';
    TestBed.inject(AiChatService).chat('hoteles').subscribe({ error: (e: Error) => error = e.message });
    const request = TestBed.inject(HttpTestingController).expectOne(`${base}/api/v1/ai/chat`);
    expect(request.request.headers.has('Authorization')).toBe(false);
    request.flush({}, { status: 429, statusText: 'Too Many Requests', headers: { 'Retry-After': '12' } });
    expect(error).toContain('Reintenta en 12 s');
    expect(auth.logout).not.toHaveBeenCalled();
  });
});
