import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AiChat } from './ai-chat';
import { API_BASE_URL } from '../../core/api.config';
import { authInterceptor } from '../../core/interceptors/auth.interceptor';
import { provideRouter } from '@angular/router';

describe('AiChat', () => {
  const api = 'https://api.example.test/api/v1/ai/chat';
  beforeEach(() => TestBed.configureTestingModule({ imports: [AiChat], providers: [
    provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
    provideRouter([]),
    { provide: API_BASE_URL, useValue: 'https://api.example.test' },
  ] }));
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  const historyApi = 'https://api.example.test/api/v1/ai/conversations/current?page=0&size=50';
  const empty = { conversationId: null, content: [], page: 0, size: 50, hasNext: false };
  const exchange = (question: string, answer: string, day: number) => ({ question, answer,
    createdAt: `2026-10-${day}T12:00:00Z`, expiresAt: `2026-11-${day}T12:00:00Z` });

  function setup(resolveHistory = true) {
    const fixture = TestBed.createComponent(AiChat); fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    if (resolveHistory) { http.expectOne(historyApi).flush(empty); fixture.detectChanges(); }
    const toggle = () => { page.querySelector<HTMLButtonElement>('.chat-launcher')!.click(); fixture.detectChanges(); };
    const fill = (value: string) => {
      const input = page.querySelector('textarea')!;
      input.value = value; input.dispatchEvent(new Event('input')); fixture.detectChanges();
    };
    const submit = () => { page.querySelector('form')!.dispatchEvent(new Event('submit', { bubbles: true, cancelable: true })); fixture.detectChanges(); };
    return { fixture, page, http, toggle, fill, submit };
  }

  it('renders verified catalog cards and safe hotel links without interpreting answer text', () => {
    const { toggle, fill, submit, http, fixture, page } = setup(); toggle(); fill('Precios en Ica'); submit();
    http.expectOne(api).flush({ answer: 'Texto de respaldo', catalog: {
      checkedAt: '2026-10-22T12:00:00Z', checkIn: '2026-12-15', checkOut: '2026-12-17', guests: 2, roomsRequested: true,
      hotels: [{ id: '00000000-0000-4000-8000-000000000001', name: 'Hotel <b>Oasis</b>', city: 'Ica', availability: 'AVAILABLE',
        rooms: [{ number: '101', capacity: 2, pricePerNight: '123.45', currency: 'PEN' }] }],
    } }); fixture.detectChanges();
    expect(page.querySelector('.hotel-card h3')!.textContent).toBe('Hotel <b>Oasis</b>');
    expect(page.querySelector('.hotel-card b')).toBeNull();
    expect(page.querySelector('.hotel-card')!.textContent).toContain('123.45 PEN');
    expect(page.querySelector('.availability')!.textContent).toContain('Disponible al consultar');
    expect(page.querySelector('.hotel-card a')!.getAttribute('href')).toBe('/hotels/00000000-0000-4000-8000-000000000001');
    expect(page.querySelector('details')!.textContent).toContain('Texto de respaldo');
    expect(page.querySelectorAll('[aria-live="polite"]').length).toBe(1);
    http.expectNone(request => request.url.includes('/hotels'));
  });

  it('does not steal focus when pending history arrives', () => {
    const { toggle, page, http, fixture } = setup(false);
    toggle();
    const close = page.querySelector<HTMLButtonElement>('.close-chat')!;
    close.focus();
    http.expectOne(historyApi).flush(empty);
    fixture.detectChanges();
    expect(document.activeElement).toBe(close);
  });

  it('keeps restored answers as labelled historical text without guessed cards or extra requests', () => {
    const { http, fixture, page } = setup(false);
    http.expectOne(historyApi).flush({ ...empty, conversationId: 'opaque', content: [exchange('Precios', 'Hotel Oasis: 100 PEN disponible', 22)] });
    fixture.detectChanges();
    expect(page.querySelector('.saved-answer')!.textContent).toContain('no se han vuelto a comprobar');
    expect(page.querySelector('app-ai-catalog-cards')).toBeNull();
    http.expectNone(api); http.expectNone(request => request.url.includes('/hotels'));
  });

  it('suggests editable questions without sending automatically and disables them while pending', () => {
    const { toggle, page, fixture, submit, http } = setup(); toggle();
    const buttons = page.querySelectorAll<HTMLButtonElement>('.suggestions button');
    buttons[0].click(); fixture.detectChanges(); expect(page.querySelector('textarea')!.value).toContain('hoteles');
    buttons[1].click(); fixture.detectChanges(); expect(page.querySelector('textarea')!.value).toContain('itinerario');
    buttons[2].click(); fixture.detectChanges(); expect(page.querySelector('textarea')!.value).toContain('platos típicos');
    expect(document.activeElement).toBe(page.querySelector('textarea')); http.expectNone(api);
    submit(); expect(page.querySelector('.suggestions')).toBeNull();
    http.expectOne(api).flush({ answer: 'Respuesta' }); fixture.detectChanges();
    expect(page.querySelector('.suggestions')).toBeNull();
  });

  it('restores history on each mount chronologically with a single welcome and no refresh after sends', () => {
    const state = setup(false); state.toggle(); state.fill('Nueva');
    state.http.expectNone(api);
    expect(state.page.querySelector('.history-loading')).not.toBeNull();
    const history = state.http.expectOne(historyApi);
    expect(history.request.withCredentials).toBe(true);
    history.flush({ ...empty, conversationId: 'opaque', content: [exchange('Dos', 'Segunda', 22), exchange('Uno', 'Primera', 21)] });
    state.fixture.detectChanges();
    expect([...state.page.querySelectorAll('.message p')].map(p => p.textContent)).toEqual([
      expect.stringContaining('¡Hola! Soy IcaStay AI'), 'Uno', 'Primera', 'Dos', 'Segunda',
    ]);
    state.submit(); const request = state.http.expectOne(api);
    expect(request.request.withCredentials).toBe(true);
    request.flush({ answer: 'Nueva respuesta' }); state.fixture.detectChanges();
    state.toggle(); state.toggle(); state.http.expectNone(historyApi);
    expect(state.page.querySelectorAll('.user-message').length).toBe(3);
    state.fixture.destroy();
    const reloaded = setup(false);
    reloaded.http.expectOne(historyApi).flush({ ...empty, conversationId: 'opaque', content: [
      exchange('Nueva', 'Nueva respuesta', 23), exchange('Dos', 'Segunda', 22), exchange('Uno', 'Primera', 21),
    ] }); reloaded.fixture.detectChanges();
    expect(reloaded.page.querySelectorAll('.user-message').length).toBe(3);
    expect(reloaded.page.querySelectorAll('.assistant-message').length).toBe(4);
    expect(reloaded.page.querySelector('[aria-live="polite"]')!.textContent).toBe('');
  });

  it('treats absent, expired or invalid sessions as the empty history contract', () => {
    const { page, toggle, fill, submit, http, fixture } = setup(); toggle();
    expect(page.querySelectorAll('.message').length).toBe(1);
    fill('Hola'); submit(); http.expectOne(api).flush({ answer: 'Hola' }); fixture.detectChanges();
    expect(page.querySelectorAll('.message').length).toBe(3);
  });

  it('sends before history arrives, cancels its snapshot and never duplicates a live message', () => {
    const { page, toggle, fill, submit, http, fixture } = setup(false); toggle();
    const pending = http.expectOne(historyApi);
    expect(page.querySelector('textarea')!.readOnly).toBe(false);
    expect(page.querySelector<HTMLButtonElement>('.send-chat')!.disabled).toBe(false);
    fill('Quiero un itinerario'); submit(); submit();
    expect(pending.cancelled).toBe(true);
    const request = http.expectOne(api);
    request.flush({ answer: 'Podemos empezar por Ica.' }); fixture.detectChanges();
    expect(page.querySelectorAll('.user-message').length).toBe(1);
    expect(page.querySelectorAll('.assistant-message').length).toBe(2);
    expect(page.querySelector('.history-loading')).toBeNull();
    expect(page.querySelector('.history-error')!.textContent).toContain('guardadas se conservan');
    expect(page.querySelector('.retry-history')).toBeNull();
    http.expectNone(historyApi);
  });

  it('retains a failed live message and retries once after cancelling restoration', () => {
    const { toggle, fill, submit, http, fixture, page } = setup(false); toggle();
    const pending = http.expectOne(historyApi);
    fill('Gastronomía de Ica'); submit();
    http.expectOne(api).flush({}, { status: 503, statusText: 'Unavailable' }); fixture.detectChanges();
    page.querySelector<HTMLButtonElement>('.message-error .retry-chat')!.click(); fixture.detectChanges();
    http.expectOne(api).flush({ answer: 'Puedes explorar los platos locales.' }); fixture.detectChanges();
    expect(pending.cancelled).toBe(true);
    expect(page.querySelectorAll('.user-message').length).toBe(1);
    expect(page.querySelectorAll('.assistant-message').length).toBe(2);
  });

  it.each([0, 503, 401, 403])('allows retrying history failure %s without duplicating it', status => {
    const { page, http, fixture, toggle } = setup(false); toggle();
    const request = http.expectOne(historyApi);
    if (status === 0) request.error(new ProgressEvent('error'));
    else request.flush({}, { status, statusText: 'Failure' });
    fixture.detectChanges();
    expect(page.querySelector<HTMLButtonElement>('.send-chat')!.disabled).toBe(false);
    page.querySelector<HTMLButtonElement>('.retry-history')!.click(); fixture.detectChanges();
    http.expectOne(historyApi).flush({ ...empty, conversationId: 'opaque', content: [exchange('Pregunta', 'Respuesta', 22)] });
    fixture.detectChanges();
    expect(page.querySelectorAll('.message').length).toBe(3);
    expect(page.querySelector('.history-error')).toBeNull();
  });

  it('continues basic chat after Mongo failure without merging a late history snapshot', () => {
    const { page, http, fixture, toggle, fill, submit } = setup(false); toggle();
    http.expectOne(historyApi).flush({}, { status: 503, statusText: 'Unavailable' }); fixture.detectChanges();
    fill('Pregunta'); submit(); http.expectOne(api).flush({ answer: 'Respuesta sin historial' }); fixture.detectChanges();
    expect(page.querySelector('.retry-history')).toBeNull();
    expect(page.querySelector('.history-error')!.textContent).toContain('volver a cargar');
    expect(page.querySelectorAll('.user-message').length).toBe(1);
  });

  it('shows bounded history and cancels pending restoration on destruction', () => {
    const first = setup(false);
    first.http.expectOne(historyApi).flush({ ...empty, conversationId: 'opaque', content: [], hasNext: true });
    first.fixture.detectChanges(); expect(first.page.textContent).toContain('últimos 50'); first.fixture.destroy();
    const second = setup(false); const pending = second.http.expectOne(historyApi);
    second.fixture.destroy(); expect(pending.cancelled).toBe(true);
  });

  it('opens, welcomes, closes with Escape and restores focus without announcing history again', () => {
    const { page, fixture, toggle } = setup();
    expect(page.querySelector<HTMLElement>('.chat-panel')!.hidden).toBe(true);
    toggle();
    expect(page.querySelector<HTMLElement>('.chat-panel')!.hidden).toBe(false);
    expect(page.querySelector('.assistant-message')!.textContent).toContain('¡Hola! Soy IcaStay AI');
    expect(document.activeElement).toBe(page.querySelector('textarea'));
    page.querySelector('textarea')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); fixture.detectChanges();
    expect(page.querySelector<HTMLElement>('.chat-panel')!.hidden).toBe(true);
    expect(document.activeElement).toBe(page.querySelector('.chat-launcher'));
    toggle(); expect(page.querySelectorAll('.assistant-message').length).toBe(1);
    expect(page.querySelector('[aria-live="polite"]')!.textContent).toBe('');
  });

  it('exposes a labelled non-modal dialog and a decorative typing indicator only while a real request is pending', () => {
    const { page, fixture, toggle, fill, submit, http } = setup(); toggle();
    const panel = page.querySelector<HTMLElement>('.chat-panel')!;
    expect(panel.getAttribute('role')).toBe('dialog'); expect(panel.getAttribute('aria-modal')).toBe('false');
    expect(page.querySelector('#' + panel.getAttribute('aria-labelledby'))!.textContent).toBe('IcaStay AI');
    expect(page.querySelector('#' + panel.getAttribute('aria-describedby'))!.textContent).toContain('generadas por IA');
    expect(page.querySelector('.chat-launcher')!.getAttribute('aria-expanded')).toBe('true');
    expect(page.querySelector('.typing')).toBeNull();
    fill('Hoteles en Ica'); submit();
    expect(page.querySelector('.chat-loading .typing')!.getAttribute('aria-hidden')).toBe('true');
    http.expectOne(api).flush({}, { status: 503, statusText: 'Unavailable' }); fixture.detectChanges();
    expect(page.querySelector('.typing')).toBeNull();
    expect(page.querySelector('.message-error')!.getAttribute('role')).toBe('alert');
    expect(page.querySelector('.message-error .retry-chat')).not.toBeNull();
  });

  it.each([[true, true], [false, false]])('cycles Tab inside the full-screen phone panel (phone=%s)', (phone, trapped) => {
    const original = window.matchMedia;
    window.matchMedia = vi.fn(() => ({ matches: phone }) as MediaQueryList);
    try {
      const { page, toggle } = setup(); toggle();
      const close = page.querySelector<HTMLButtonElement>('.new-conversation')! // First focusable control of the header;
      const send = page.querySelector<HTMLButtonElement>('.send-chat')!;
      send.focus();
      const tab = new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true });
      send.dispatchEvent(tab);
      expect(tab.defaultPrevented).toBe(trapped);
      expect(document.activeElement).toBe(trapped ? close : send);
      if (trapped) {
        const back = new KeyboardEvent('keydown', { key: 'Tab', shiftKey: true, bubbles: true, cancelable: true });
        close.dispatchEvent(back); expect(document.activeElement).toBe(send);
      }
    } finally { window.matchMedia = original; }
  });

  it('posts anonymously, renders text safely and blocks duplicate sends while loading', () => {
    const { page, fixture, toggle, fill, submit, http } = setup(); toggle(); fill('  Hola Ica  '); submit(); submit();
    const request = http.expectOne(api);
    expect(request.request.body).toEqual({ message: 'Hola Ica' });
    expect(request.request.method).toBe('POST');
    expect(request.request.headers.has('Authorization')).toBe(false);
    expect(page.querySelector('.chat-loading')).not.toBeNull();
    expect(page.querySelector<HTMLButtonElement>('.send-chat')!.disabled).toBe(true);
    expect(page.querySelectorAll('.user-message').length).toBe(1);
    request.flush({ answer: '<b>Consulta el catálogo</b>' }); fixture.detectChanges();
    expect(page.querySelectorAll('.assistant-message').length).toBe(2);
    expect(page.querySelector('.chat-history b')).toBeNull();
    expect(page.querySelector('.chat-history')!.textContent).toContain('<b>Consulta el catálogo</b>');
    expect(page.querySelector('.chat-loading')).toBeNull();
    expect(page.querySelector<HTMLButtonElement>('.send-chat')!.disabled).toBe(false);
    expect(page.querySelectorAll('[aria-live="polite"]').length).toBe(1);
    expect(page.querySelector('[aria-live="polite"]')!.textContent).toContain('Consulta el catálogo');
  });

  it.each(['', '  \n\t ', 'a'.repeat(1001)])('rejects invalid input (%s)', value => {
    const { toggle, fill, submit, http, page } = setup(); toggle(); fill(value); submit();
    http.expectNone(api); expect(page.querySelector('.validation')!.textContent).toContain('1000');
    expect(page.querySelectorAll('.user-message').length).toBe(0);
  });

  it('accepts exactly 1000 characters and Enter, but not Shift+Enter or IME Enter', () => {
    const { toggle, fill, http, page, fixture } = setup(); toggle(); fill('a'.repeat(1000));
    const input = page.querySelector('textarea')!;
    for (const options of [{ shiftKey: true }, { isComposing: true }]) {
      const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true, ...options });
      input.dispatchEvent(event); expect(event.defaultPrevented).toBe(false); http.expectNone(api);
    }
    const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true });
    input.dispatchEvent(event); fixture.detectChanges(); expect(event.defaultPrevented).toBe(true);
    http.expectOne(api).flush({ answer: 'Respuesta' }); fixture.detectChanges();
  });

  it.each([0, 503, 504, 500])('handles error %s and retries without duplicating the question', status => {
    const { toggle, fill, submit, http, page, fixture } = setup(); toggle(); fill('Pregunta'); submit();
    const request = http.expectOne(api);
    if (status === 0) request.error(new ProgressEvent('error'));
    else request.flush({ secret: 'internal-details' }, { status, statusText: 'Failure' });
    fixture.detectChanges(); expect(page.querySelector('.message-error')).not.toBeNull();
    expect(page.textContent).not.toContain('internal-details');
    page.querySelector<HTMLButtonElement>('.retry-chat')!.click(); fixture.detectChanges();
    expect(page.querySelectorAll('.user-message').length).toBe(1);
    const retry = http.expectOne(api); expect(retry.request.body).toEqual({ message: 'Pregunta' });
    retry.flush({ answer: 'Respuesta' }); fixture.detectChanges();
    expect(page.querySelectorAll('.user-message').length).toBe(1);
    expect(page.querySelectorAll('.assistant-message').length).toBe(2);
    expect(page.querySelector('.message-error')).toBeNull();
  });

  it('keeps messages on close and cancels pending requests on destruction', () => {
    const { toggle, fill, submit, http, page, fixture } = setup(); toggle(); fill('Consulta'); submit();
    const request = http.expectOne(api); toggle(); expect(request.cancelled).toBe(false);
    toggle(); expect(page.querySelectorAll('.user-message').length).toBe(1);
    fixture.destroy(); expect(request.cancelled).toBe(true);
    expect(() => request.flush({ answer: 'late' })).toThrow();
  });

  describe('IA-07.3.1 layout and composer', () => {
    it('hides the launcher while open and keeps all AI and privacy notices reachable', () => {
      const { page, toggle } = setup();
      const launcher = page.querySelector<HTMLButtonElement>('.chat-launcher')!;
      expect(launcher.hidden).toBe(false); toggle(); expect(launcher.hidden).toBe(true);
      expect(page.querySelector('#icastay-ai-subtitle')!.textContent).toContain('verifica precios y fechas');
      expect(page.querySelector('#icastay-ai-help')!.textContent).toContain('No compartas contraseñas ni datos personales');
      const info = page.querySelector<HTMLButtonElement>('.info-toggle')!;
      const notice = page.querySelector<HTMLElement>('#icastay-ai-privacy')!;
      expect(info.getAttribute('aria-controls')).toBe('icastay-ai-privacy');
      expect(notice.hidden).toBe(true); expect(info.getAttribute('aria-expanded')).toBe('false');
      info.click(); toggle(); toggle();
      expect(notice.hidden).toBe(false); expect(info.getAttribute('aria-expanded')).toBe('true');
      expect(notice.textContent).toContain('vencen tras 30 días'); expect(notice.textContent).toContain('no se vuelven a comprobar');
    });

    it('toggles expanded mode with an accessible pressed state', () => {
      const { page, fixture, toggle } = setup(); toggle();
      const button = page.querySelector<HTMLButtonElement>('.expand-toggle')!;
      const panel = page.querySelector<HTMLElement>('.chat-panel')!;
      expect(button.getAttribute('aria-pressed')).toBe('false'); expect(button.getAttribute('aria-label')).toBe('Ampliar chat');
      button.click(); fixture.detectChanges();
      expect(panel.classList).toContain('is-expanded'); expect(button.getAttribute('aria-pressed')).toBe('true');
      expect(button.getAttribute('aria-label')).toBe('Restaurar tamaño del chat');
      button.click(); fixture.detectChanges(); expect(panel.classList).not.toContain('is-expanded');
    });

    it('does not show validation on an untouched or blurred empty chat', () => {
      const { page, fixture, toggle } = setup(); toggle();
      const input = page.querySelector('textarea')!;
      input.dispatchEvent(new Event('blur')); fixture.detectChanges();
      expect(page.querySelector('.validation')!.textContent!.trim()).toBe('');
      expect(input.getAttribute('aria-invalid')).toBe('false');
      expect(page.querySelector('.composer')!.classList).not.toContain('invalid');
    });

    it('clears validation after a valid edit and shows the counter only near the limit', () => {
      const { page, toggle, submit, fill } = setup(); toggle(); submit();
      expect(page.querySelector('textarea')!.getAttribute('aria-invalid')).toBe('true');
      fill('Hola'); expect(page.querySelector('.validation')!.textContent!.trim()).toBe('');
      expect(page.querySelector('.char-count')).toBeNull();
      fill('a'.repeat(799)); expect(page.querySelector('.char-count')).toBeNull();
      fill('a'.repeat(800)); expect(page.querySelector('.char-count')!.textContent).toBe('800/1000');
      fill('a'.repeat(1001));
      expect(page.querySelector('.char-count')!.classList).toContain('over');
      expect(page.querySelector('.validation')!.textContent).toContain('1000');
    });

    it('uses an icon send button with an accessible name that reflects the pending state', () => {
      const { page, toggle, fill, submit, http, fixture } = setup(); toggle();
      const send = page.querySelector<HTMLButtonElement>('.send-chat')!;
      expect(send.closest('.composer')).not.toBeNull(); expect(send.getAttribute('aria-label')).toBe('Enviar pregunta');
      fill('Hoteles'); submit(); expect(send.getAttribute('aria-label')).toBe('Esperando respuesta');
      expect(page.querySelector('textarea')!.readOnly).toBe(true);
      http.expectOne(api).flush({ answer: 'Ok' }); fixture.detectChanges();
      expect(send.getAttribute('aria-label')).toBe('Enviar pregunta'); expect(page.querySelector('textarea')!.value).toBe('');
    });

    it('hides initial suggestions when restored history exists', () => {
      const { http, fixture, page } = setup(false);
      expect(page.querySelector('.suggestions')).toBeNull();
      http.expectOne(historyApi).flush({ ...empty, conversationId: 'opaque', content: [exchange('Hola', 'Hola', 22)] });
      fixture.detectChanges(); expect(page.querySelector('.suggestions')).toBeNull();
    });

    it('follows new answers while at the bottom but offers a jump button when the reader scrolled up', () => {
      const { page, toggle, fill, submit, http, fixture } = setup(); toggle();
      const history = page.querySelector<HTMLElement>('.chat-history')!;
      Object.defineProperties(history, { scrollHeight: { configurable: true, value: 2000 }, clientHeight: { configurable: true, value: 400 } });
      fill('Uno'); submit(); expect(history.scrollTop).toBe(1600);
      history.scrollTop = 200; history.dispatchEvent(new Event('scroll'));
      http.expectOne(api).flush({ answer: 'Respuesta' }); fixture.detectChanges();
      expect(history.scrollTop).toBe(200);
      const jump = page.querySelector<HTMLButtonElement>('.jump-latest')!; expect(jump.textContent).toContain('Nueva respuesta');
      jump.click(); fixture.detectChanges();
      expect(history.scrollTop).toBe(1600); expect(page.querySelector('.jump-latest')).toBeNull();
    });
  });
});
