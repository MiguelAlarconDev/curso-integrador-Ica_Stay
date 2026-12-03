import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AI_API_BASE_URL, API_BASE_URL } from '../api.config';
import { AiChatService } from './ai-chat.service';
import { AuthService } from './auth.service';
import { authInterceptor } from '../interceptors/auth.interceptor';
import { environment as production } from '../../../environments/environment.production';
import { environment as development } from '../../../environments/environment';

describe('AI production proxy', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [
    provideHttpClient(withInterceptors([authInterceptor])), provideHttpClientTesting(),
    { provide: API_BASE_URL, useValue: production.apiBaseUrl },
    { provide: AI_API_BASE_URL, useValue: production.aiApiBaseUrl },
    { provide: AuthService, useValue: { token: () => 'synthetic-jwt' } },
  ] }));
  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('uses relative AI URLs, cookies and no JWT without fabricating browser headers', () => {
    expect(production.aiApiBaseUrl).toBe('');
    const service = TestBed.inject(AiChatService);
    service.chat('Hola').subscribe();
    service.currentConversation().subscribe();
    const http = TestBed.inject(HttpTestingController);
    const chat = http.expectOne('/api/v1/ai/chat');
    const history = http.expectOne('/api/v1/ai/conversations/current?page=0&size=50');
    for (const request of [chat, history]) {
      expect(request.request.withCredentials).toBe(true);
      for (const header of ['Authorization', 'Origin', 'Sec-Fetch-Site']) {
        expect(request.request.headers.has(header)).toBe(false);
      }
    }
    chat.flush({ answer: 'Hola' });
    history.flush({ conversationId: null, content: [], page: 0, size: 50, hasNext: false });
  });

  it('preserves Render URLs and JWT for other endpoints', () => {
    TestBed.inject(HttpClient).get(`${production.apiBaseUrl}/api/v1/reservations`).subscribe();
    const request = TestBed.inject(HttpTestingController).expectOne(`${production.apiBaseUrl}/api/v1/reservations`);
    expect(request.request.withCredentials).toBe(false);
    expect(request.request.headers.get('Authorization')).toBe('Bearer synthetic-jwt');
    request.flush({});
    expect(development.aiApiBaseUrl).toBeNull();
    expect(development.apiBaseUrl).toBe('http://localhost:8080');
  });
});
