import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { AiChat } from './ai-chat';
import { AiCatalogCards } from './ai-catalog-cards';
import { API_BASE_URL } from '../../core/api.config';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { AuthService } from '../../core/services/auth.service';
import { readAiCatalog } from '../../core/models/ai-catalog-validation';
import { AiCatalog, AiRoomSelection } from '../../core/models/ai-chat';

const base = 'https://api.example.test';
const chatApi = `${base}/api/v1/ai/chat`;
const prepareApi = `${base}/api/v1/ai/actions/prepare`;
const historyApi = `${base}/api/v1/ai/conversations/current?page=0&size=50`;
const HOTEL = '11111111-1111-4111-8111-111111111111';
const ROOM_A = '33333333-3333-4333-8333-333333333333';
const ROOM_B = '44444444-4444-4444-8444-444444444444';
const ACTION = '55555555-5555-4555-8555-555555555555';
const catalog = (rooms = [{ id: ROOM_A, number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' },
  { id: ROOM_B, number: '301', capacity: 4, pricePerNight: '320.00', currency: 'PEN' }]): AiCatalog => ({
  checkedAt: '2030-01-01T12:00:00Z', checkIn: '2030-01-05', checkOut: '2030-01-07', guests: 2, roomsRequested: true,
  hotels: [{ id: HOTEL, name: 'Oasis', city: 'Ica', availability: 'AVAILABLE', rooms }],
});
const card = { id: ACTION, type: 'CREATE', hotelName: 'Oasis', roomNumber: '301', checkIn: '2030-01-05', checkOut: '2030-01-07',
  guests: 2, nights: 2, pricePerNight: '320.00', total: '640.00', currency: 'PEN', expiresAt: '2030-01-01T12:10:00Z' };

@Component({ template: '' }) class Page {}

describe('04.4.4 Reservar from availability cards', () => {
  const role = { value: 'USER' as string | null };
  const auth = { token: () => role.value ? 'guest-token' : null, hasRole: (wanted: string) => role.value === wanted, logout: vi.fn() };
  beforeEach(() => {
    role.value = 'USER';
    TestBed.configureTestingModule({ imports: [AiChat, AiCatalogCards], providers: [
      provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
      provideRouter([{ path: 'login', component: Page }, { path: 'hotels/:id', component: Page }]),
      { provide: API_BASE_URL, useValue: base }, { provide: AuthService, useValue: auth },
    ] });
  });
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  function chatWithCards() {
    const fixture = TestBed.createComponent(AiChat); fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    http.expectOne(historyApi).flush({ conversationId: null, content: [], page: 0, size: 50, hasNext: false });
    page.querySelector<HTMLButtonElement>('.chat-launcher')!.click(); fixture.detectChanges();
    const input = page.querySelector('textarea')!;
    input.value = 'Hoteles en Ica del 5 al 7 de enero para 2'; input.dispatchEvent(new Event('input')); fixture.detectChanges();
    page.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })); fixture.detectChanges();
    http.expectOne(chatApi).flush({ answer: 'Disponibilidad', catalog: catalog() }); fixture.detectChanges();
    const buttons = () => Array.from(page.querySelectorAll<HTMLButtonElement>('button.reserve'));
    return { fixture, page, http, buttons };
  }

  it('prepares the confirmation card for the pressed room with real ids, once, without a chat message', () => {
    const { fixture, page, http, buttons } = chatWithCards();
    expect(buttons().map(button => button.getAttribute('aria-label')))
      .toEqual(['Reservar habitación 101 en Oasis', 'Reservar habitación 301 en Oasis']);
    buttons()[1].click(); buttons()[1].click(); buttons()[0].click(); fixture.detectChanges();

    const request = http.expectOne(prepareApi); // Duplicate clicks never send a second request.
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ hotelId: HOTEL, roomId: ROOM_B, checkIn: '2030-01-05', checkOut: '2030-01-07', guests: 2 });
    expect(request.request.headers.get('Authorization')).toBe('Bearer guest-token');
    expect(request.request.withCredentials).toBe(true);
    expect(buttons().every(button => button.disabled)).toBe(true);
    expect(buttons()[1].textContent).toContain('Preparando…');
    expect(buttons()[1].getAttribute('aria-busy')).toBe('true');
    expect(page.querySelector('.user-message:last-of-type')!.textContent).toContain('Reservar la habitación 301 en Oasis (2030-01-05 → 2030-01-07, 2 huéspedes)');
    http.expectNone(chatApi);

    request.flush({ answer: 'Revisa los datos y pulsa **Confirmar reserva** para crearla.', action: card }); fixture.detectChanges();
    expect(page.querySelector('.action-card h3')!.textContent).toContain('Confirma tu reserva');
    expect(page.querySelector('.action-card')!.textContent).toContain('640.00 PEN');
    expect(page.querySelector<HTMLButtonElement>('.action-card .confirm')!.textContent).toContain('Confirmar reserva');
    expect(buttons().every(button => !button.disabled)).toBe(true);
    // Nothing is confirmed without pressing the card's own button.
    http.expectNone(request => request.url.includes('/confirm'));
  });

  it('shows stale availability visibly with refreshed cards and retries a failed preparation as a preparation', () => {
    const { fixture, page, http, buttons } = chatWithCards();
    buttons()[1].click(); fixture.detectChanges();
    http.expectOne(prepareApi).flush({ answer: 'Esa habitación ya no está disponible para esas fechas y huéspedes. Estas son las habitaciones disponibles ahora:',
      catalog: catalog([{ id: ROOM_A, number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' }]),
      links: [{ label: 'Ver hotel', path: `/hotels/${HOTEL}` }] });
    fixture.detectChanges();
    const last = page.querySelectorAll('.assistant-message')[page.querySelectorAll('.assistant-message').length - 1];
    expect(last.querySelector('details')).toBeNull();
    expect(last.textContent).toContain('ya no está disponible');
    expect(last.querySelectorAll('button.reserve').length).toBe(1);

    last.querySelector<HTMLButtonElement>('button.reserve')!.click(); fixture.detectChanges();
    http.expectOne(prepareApi).flush(null, { status: 503, statusText: 'Unavailable' }); fixture.detectChanges();
    expect(page.textContent).toContain('No pudimos preparar la reserva. No se realizó ningún cambio');
    page.querySelector<HTMLButtonElement>('.retry-chat')!.click(); fixture.detectChanges();
    const retry = http.expectOne(prepareApi);
    expect(retry.request.body.roomId).toBe(ROOM_A);
    http.expectNone(chatApi);
    retry.flush({ answer: 'Revisa los datos', action: { ...card, roomNumber: '101' } }); fixture.detectChanges();
    expect(page.querySelectorAll('.action-card').length).toBe(1);
  });

  it('offers the login instead of the button when the user is not a guest', async () => {
    role.value = null;
    const { fixture, page, http, buttons } = chatWithCards();
    expect(buttons().length).toBe(0);
    const login = page.querySelector<HTMLAnchorElement>('a.reserve-login')!;
    expect(login.textContent).toContain('Inicia sesión para reservar');
    login.click(); await fixture.whenStable();
    const url = TestBed.inject(Router).parseUrl(TestBed.inject(Router).url);
    expect(url.root.children['primary'].segments.map(segment => segment.path)).toEqual(['login']);
    expect(url.queryParams['returnUrl']).toBe(`/hotels/${HOTEL}?checkIn=2030-01-05&checkOut=2030-01-07&guests=2`);
    http.expectNone(prepareApi);

    role.value = 'HOTEL_ADMIN';
    fixture.detectChanges();
    expect(buttons().length).toBe(0);
  });

  it('only shows the button for dated, available rooms with a verified id and blocks it while busy', () => {
    const fixture = TestBed.createComponent(AiCatalogCards);
    const emitted: AiRoomSelection[] = [];
    fixture.componentInstance.book.subscribe(selection => emitted.push(selection));
    fixture.componentRef.setInput('canBook', true);
    fixture.componentRef.setInput('catalog', catalog([{ number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' } as never]));
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('button.reserve').length).toBe(0);

    fixture.componentRef.setInput('catalog', { ...catalog(), checkIn: null, checkOut: null, guests: null, roomsRequested: true,
      hotels: [{ ...catalog().hotels[0], availability: 'UNKNOWN' }] });
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelectorAll('button.reserve').length).toBe(0);

    fixture.componentRef.setInput('catalog', catalog());
    fixture.componentRef.setInput('busy', true);
    fixture.detectChanges();
    const button = fixture.nativeElement.querySelector('button.reserve') as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    button.click();
    expect(emitted).toEqual([]);
    fixture.componentRef.setInput('busy', false);
    fixture.detectChanges();
    button.click();
    expect(emitted).toEqual([{ hotelId: HOTEL, roomId: ROOM_A, checkIn: '2030-01-05', checkOut: '2030-01-07', guests: 2,
      hotelName: 'Oasis', roomNumber: '101' }]);
  });

  it('accepts room ids only as UUIDs and keeps older cards without ids valid', () => {
    expect(readAiCatalog(catalog())).toBeDefined();
    expect(readAiCatalog(catalog([{ number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' } as never]))).toBeDefined();
    expect(readAiCatalog(catalog([{ id: 'x', number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' }]))).toBeUndefined();
    expect(readAiCatalog(catalog([{ id: 7, number: '101', capacity: 2, pricePerNight: '150.00', currency: 'PEN' } as never]))).toBeUndefined();
  });
});
