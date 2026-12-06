import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AiChat } from './ai-chat';
import { API_BASE_URL } from '../../core/api.config';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { AuthService } from '../../core/services/auth.service';

/** 04.4.1 New conversation. */
describe('AiChat new conversation', () => {
  const base = 'https://api.example.test';
  const chatApi = `${base}/api/v1/ai/chat`;
  const newApi = `${base}/api/v1/ai/conversations`;
  const historyApi = `${base}/api/v1/ai/conversations/current?page=0&size=50`;
  const empty = { conversationId: null, content: [], page: 0, size: 50, hasNext: false };
  const NEW_ID = '7d0f7a52-3c1e-4b8a-9f3e-2b4c6d8e0f12';
  const card = { id: '11111111-1111-4111-8111-111111111111', type: 'CREATE', hotelName: 'Oasis', roomNumber: '101',
    checkIn: '2030-01-02', checkOut: '2030-01-04', guests: 2, nights: 2, pricePerNight: '150.00', total: '300.00',
    currency: 'PEN', expiresAt: '2030-01-02T01:10:00Z' };
  const auth = { token: () => 'guest-token', hasRole: (role: string) => role === 'USER', logout: vi.fn(), role: () => 'USER' };

  beforeEach(() => TestBed.configureTestingModule({ imports: [AiChat], providers: [
    provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(), provideRouter([]),
    { provide: API_BASE_URL, useValue: base }, { provide: AuthService, useValue: auth },
  ] }));
  afterEach(() => { TestBed.inject(HttpTestingController).verify(); vi.restoreAllMocks(); });

  function setup(resolveHistory = true) {
    const fixture = TestBed.createComponent(AiChat); fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    if (resolveHistory) { http.expectOne(historyApi).flush(empty); fixture.detectChanges(); }
    page.querySelector<HTMLButtonElement>('.chat-launcher')!.click(); fixture.detectChanges();
    const ask = (value: string) => {
      const input = page.querySelector('textarea')!;
      input.value = value; input.dispatchEvent(new Event('input')); fixture.detectChanges();
      page.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })); fixture.detectChanges();
    };
    const reset = () => { page.querySelector<HTMLButtonElement>('.new-conversation')!.click(); fixture.detectChanges(); };
    return { fixture, page, http, ask, reset };
  }

  it('has an accessible header button with the MessageSquarePlus icon and tooltip', () => {
    const { page } = setup();
    const button = page.querySelector<HTMLButtonElement>('.chat-header .new-conversation')!;
    expect(button.getAttribute('aria-label')).toBe('Nueva conversación');
    expect(button.getAttribute('title')).toBe('Nueva conversación');
    expect(button.querySelector('[data-icon-stub="MessageSquarePlus"]')).not.toBeNull();
  });

  it('resets directly without native dialogs: clears messages, cards and suggestions and gets a new conversation id', () => {
    const { page, http, ask, reset, fixture } = setup();
    ask('quiero reservar');
    http.expectOne(chatApi).flush({ answer: 'Revisa y confirma.', action: card }); fixture.detectChanges();
    expect(page.querySelector('.action-card')).not.toBeNull();
    expect(page.querySelector('.suggestions, [class*="suggest"]')).toBeNull();

    const confirm = vi.spyOn(globalThis, 'confirm'), alert = vi.spyOn(globalThis, 'alert').mockImplementation(() => undefined);
    reset();
    expect(confirm).not.toHaveBeenCalled();
    expect(alert).not.toHaveBeenCalled();
    expect(page.querySelector<HTMLButtonElement>('.new-conversation')!.disabled).toBe(true);
    reset(); // Disabled while resetting: a second click sends nothing.
    const request = http.expectOne(newApi);
    expect(request.request.method).toBe('POST');
    expect(request.request.withCredentials).toBe(true);
    expect(request.request.headers.has('Authorization')).toBe(false); // Session cookie only; account untouched.
    request.flush({ conversationId: NEW_ID }, { status: 201, statusText: 'Created' }); fixture.detectChanges();
    expect(page.textContent).not.toContain('quiero reservar');
    expect(page.querySelector('.action-card')).toBeNull();
    expect(page.textContent).toContain('¡Hola! Soy IcaStay AI');
    expect(page.querySelector('.user-message')).toBeNull();
    expect(page.querySelector('[class*="suggest"]')).not.toBeNull();
    expect(auth.logout).not.toHaveBeenCalled();
  });

  it('also resets an empty conversation and re-enables the button afterwards', () => {
    const { page, http, reset, fixture } = setup();
    reset();
    http.expectOne(newApi).flush({ conversationId: NEW_ID }); fixture.detectChanges();
    expect(page.querySelector<HTMLButtonElement>('.new-conversation')!.disabled).toBe(false);
  });

  it('ignores pending history and late answers of the previous conversation', () => {
    const { page, http, reset, fixture } = setup(false);
    const pendingHistory = http.expectOne(historyApi);
    reset();
    expect(pendingHistory.cancelled).toBe(true);
    http.expectOne(newApi).flush({ conversationId: NEW_ID }); fixture.detectChanges();
    expect(page.textContent).not.toContain('Recuperando conversación');

    const { ask } = { ask: (value: string) => {
      const input = page.querySelector('textarea')!;
      input.value = value; input.dispatchEvent(new Event('input')); fixture.detectChanges();
      page.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })); fixture.detectChanges();
    } };
    ask('pregunta vieja');
    const inFlight = http.expectOne(chatApi);
    reset();
    expect(inFlight.cancelled).toBe(true); // Aborted before the new conversation is requested.
    http.expectOne(newApi).flush({ conversationId: NEW_ID }); fixture.detectChanges();
    expect(page.textContent).not.toContain('pregunta vieja');
    expect(page.querySelector('textarea')!.disabled).toBe(false);
  });

  it('keeps the conversation and reports an error when the backend cannot start a new one', () => {
    const { page, http, ask, reset, fixture } = setup();
    ask('hola');
    http.expectOne(chatApi).flush({ answer: 'Hola' }); fixture.detectChanges();
    reset();
    expect(page.querySelector<HTMLButtonElement>('.new-conversation')!.disabled).toBe(true); // No concurrent resets.
    http.expectOne(newApi).flush({}, { status: 503, statusText: 'Unavailable' }); fixture.detectChanges();
    expect(page.textContent).toContain('hola');
    expect(page.querySelector('.reset-error')!.textContent).toContain('No pudimos iniciar una nueva conversación');
  });
});
