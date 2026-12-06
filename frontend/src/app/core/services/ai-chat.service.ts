import { inject, Injectable } from '@angular/core';
import { HttpClient, HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { catchError, map, of, throwError, timeout, TimeoutError } from 'rxjs';
import { AI_API_BASE_URL } from '../api.config';
import { AiChatResponse, AiConfirmResult, AiConversationPage } from '../models/ai-chat';
import { readAiCatalog } from '../models/ai-catalog-validation';
import { readAiAction, readAiConfirmResult, readAiLinks, readAiReservations } from '../models/ai-agent-validation';
import { AuthService } from './auth.service';

@Injectable({ providedIn: 'root' })
export class AiChatService {
  private readonly http = inject(HttpClient);
  private readonly baseUrl = inject(AI_API_BASE_URL);
  private readonly auth = inject(AuthService);

  /**
   * Guest accounts send their JWT so the backend can serve the reservation agent. Other roles and anonymous visitors
   * stay anonymous; the interceptor never adds it to AI routes, so a 401 here never logs the user out.
   */
  private headers(): HttpHeaders {
    const token = typeof this.auth.hasRole === 'function' && this.auth.hasRole('USER') ? this.auth.token() : null;
    return token ? new HttpHeaders({ Authorization: `Bearer ${token}` }) : new HttpHeaders();
  }

  /** Confirms an assistant action card. Business outcomes (409/410/503) carry a validated body. */
  confirmAction(id: string) {
    return this.http.post<AiConfirmResult>(`${this.baseUrl.replace(/\/$/, '')}/api/v1/ai/actions/${encodeURIComponent(id)}/confirm`, null,
      { withCredentials: true, headers: this.headers() }).pipe(
      timeout(30_000),
      map(response => {
        const result = readAiConfirmResult(response);
        if (!result) throw new Error('Invalid response');
        return result;
      }),
      catchError((error: unknown) => {
        if (error instanceof HttpErrorResponse) {
          const result = readAiConfirmResult(error.error);
          if (result) return of(result);
        }
        const status = error instanceof HttpErrorResponse ? error.status : null;
        return throwError(() => new Error(status === 401 || status === 403
          ? 'Tu sesión no permite confirmar esta acción. Inicia sesión con tu cuenta de huésped.'
          : status === 404 ? 'Esta confirmación ya no está disponible. Pide de nuevo la acción en el chat.'
          : 'No pudimos confirmar ahora. No se realizó ningún cambio; puedes reintentar.'));
      }),
    );
  }

  currentConversation() {
    return this.http.get<AiConversationPage>(`${this.baseUrl.replace(/\/$/, '')}/api/v1/ai/conversations/current`, {
      withCredentials: true, params: { page: 0, size: 50 },
    }).pipe(
      // Restoration crosses the same proxy/backend startup as chat. Keep a bounded
      // deadline without discarding a valid conversation after only ten seconds.
      timeout(70_000),
      map(response => {
        if (!response || (response.conversationId !== null && typeof response.conversationId !== 'string')
          || response.page !== 0 || response.size !== 50 || typeof response.hasNext !== 'boolean'
          || !Array.isArray(response.content) || response.content.length > 50
          || (response.conversationId === null && (response.content.length > 0 || response.hasNext))
          || response.content.some(item => !item || typeof item.question !== 'string' || !item.question.trim()
            || item.question.length > 1000 || typeof item.answer !== 'string' || !item.answer.trim()
            || item.answer.length > 16000 || typeof item.createdAt !== 'string' || !Number.isFinite(Date.parse(item.createdAt))
            || typeof item.expiresAt !== 'string' || !Number.isFinite(Date.parse(item.expiresAt)))) {
          throw new Error('Invalid history');
        }
        // Backend order is createdAt DESC/id DESC. Reverse preserves its tie ordering.
        return { ...response, content: [...response.content].reverse() };
      }),
      catchError((error: unknown) => {
        const status = error instanceof HttpErrorResponse ? error.status : null;
        const message = error instanceof TimeoutError || status === 504
          ? 'La recuperación de la conversación tardó demasiado. Puedes reintentar.'
          : status === 0 ? 'No pudimos conectar para recuperar la conversación. Revisa tu conexión y reintenta.'
          : status === 503 ? 'El historial no está disponible temporalmente. Puedes reintentar o seguir preguntando.'
          : 'No pudimos recuperar la conversación por un error del servidor o una respuesta inválida. Puedes reintentar.';
        return throwError(() => new Error(message));
      }),
    );
  }

  chat(message: string) {
    return this.http.post<AiChatResponse>(`${this.baseUrl.replace(/\/$/, '')}/api/v1/ai/chat`, { message },
      { withCredentials: true, headers: this.headers() }).pipe(
      timeout(70_000),
      map(response => {
        if (typeof response?.answer !== 'string' || !response.answer.trim()) throw new Error('Invalid response');
        return { answer: response.answer.trim(), catalog: readAiCatalog(response.catalog), action: readAiAction(response.action),
          reservations: readAiReservations(response.reservations), links: readAiLinks(response.links) };
      }),
      catchError((error: unknown) => {
        const status = error instanceof HttpErrorResponse ? error.status : null;
        const message = error instanceof TimeoutError || status === 504
          ? 'El asistente tardó demasiado en responder. Puedes reintentar.'
          : status === 0 ? 'No pudimos conectar con IcaStay. Revisa tu conexión y reintenta.'
          : status === 429 ? rateLimited(error as HttpErrorResponse)
          : status === 503 ? 'El asistente está ocupado o temporalmente no disponible. Reintenta en unos momentos.'
          : 'No pudimos obtener una respuesta. Puedes reintentar en unos momentos.';
        return throwError(() => new Error(message));
      }),
    );
  }
}

/** 429 honours the backend Retry-After (seconds) so the user is not invited to retry immediately. */
function rateLimited(error: HttpErrorResponse): string {
  const seconds = Number(error.headers?.get('Retry-After'));
  return Number.isInteger(seconds) && seconds > 0 && seconds <= 600
    ? `El asistente alcanzó su límite de uso temporal. Reintenta en ${seconds} s.`
    : 'El asistente alcanzó su límite de uso temporal. Reintenta en unos momentos.';
}
