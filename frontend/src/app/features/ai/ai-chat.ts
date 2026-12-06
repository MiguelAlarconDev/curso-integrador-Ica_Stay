import { AfterViewChecked, OnInit, ChangeDetectionStrategy, Component, DestroyRef, ElementRef, computed, inject, signal, viewChild } from '@angular/core';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { finalize, Subscription } from 'rxjs';
import { AiChatService } from '../../core/services/ai-chat.service';
import { AiActionCard, AiCatalog, AiLink, AiReservationItem, AiRoomSelection } from '../../core/models/ai-chat';
import { AuthService } from '../../core/services/auth.service';
import { AiAgentCards } from './ai-agent-cards';
import { AiCatalogCards } from './ai-catalog-cards';
import { RichText } from '../../shared/rich-text/rich-text';
import { LucideMessageSquarePlus } from '@lucide/angular';

interface ChatMessage {
  id: number; role: 'user' | 'assistant'; text: string; error?: string; catalog?: AiCatalog; historical?: boolean;
  action?: AiActionCard; reservations?: AiReservationItem[]; links?: AiLink[];
  /** 04.4.4: a «Reservar» press, echoed locally; retrying it prepares the card again (never sent as chat text). */
  selection?: AiRoomSelection;
  /** Answer to a «Reservar» press: its text (for example, «ya no está disponible») stays visible above refreshed cards. */
  notice?: boolean;
}

const MAX_LENGTH = 1000;
const WELCOME: ChatMessage = {
  id: 0, role: 'assistant', text: '¡Hola! Soy IcaStay AI. Te ayudo a planear tu viaje: destinos, gastronomía, transporte e itinerarios, con especial atención a Ica. También puedo consultar alojamientos del catálogo. ¿Qué te gustaría explorar?',
};
const COUNTER_FROM = 800;
const FIELD_MAX_HEIGHT = 160;
/** Distance (px) from the bottom under which the reader is considered to be following the conversation. */
const FOLLOW_THRESHOLD = 80;

@Component({
  selector: 'app-ai-chat', imports: [ReactiveFormsModule, AiCatalogCards, AiAgentCards, RichText, LucideMessageSquarePlus],
  templateUrl: './ai-chat.html', styleUrls: ['./ai-chat.css', './ai-chat-composer.css', './ai-chat-messages.css'], changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.is-open]': 'open()', '[style.--chat-vh]': 'viewportHeight()' },
})
export class AiChat implements AfterViewChecked, OnInit {
  private readonly service = inject(AiChatService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly auth = inject(AuthService);
  private readonly field = viewChild<ElementRef<HTMLTextAreaElement>>('field');
  private readonly launcher = viewChild<ElementRef<HTMLButtonElement>>('launcher');
  private readonly history = viewChild<ElementRef<HTMLElement>>('history');
  private focusTarget: 'field' | 'launcher' | null = null;
  /** 'bottom' follows the conversation; a message id scrolls to that answer's start when it is taller than the view. */
  private scrollPending: 'bottom' | number | null = null;
  private resizePending = false;
  private following = true;
  private nextId = 1;
  private historyRequest?: Subscription;
  private chatRequest?: Subscription;
  /** Incremented on every new conversation; late callbacks of an older generation are ignored. */
  private generation = 0;
  protected readonly open = signal(false);
  protected readonly expanded = signal(false);
  protected readonly infoOpen = signal(false);
  protected readonly unseen = signal(false);
  protected readonly attempted = signal(false);
  protected readonly viewportHeight = signal<string | null>(null);
  protected readonly loading = signal(false);
  protected readonly historyLoading = signal(false);
  protected readonly historyError = signal('');
  protected readonly historyTruncated = signal(false);
  protected readonly started = signal(false);
  protected readonly announcement = signal('');
  protected readonly resetting = signal(false);
  protected readonly resetError = signal('');
  protected readonly messages = signal<ChatMessage[]>([WELCOME]);
  /** 04.4.4 Guest accounts can press «Reservar»; anyone else is offered the login. */
  protected readonly canBook = computed(() => this.auth.hasRole('USER'));
  /** Room whose confirmation card is being prepared. */
  protected readonly pendingRoom = signal<string | null>(null);
  protected readonly message = new FormControl('', { nonNullable: true, validators: [
    Validators.maxLength(MAX_LENGTH), control => typeof control.value === 'string' && control.value.trim() ? null : { blank: true },
  ] });
  private readonly value = toSignal(this.message.valueChanges, { initialValue: '' });
  protected readonly length = computed(() => this.value().length);
  protected readonly nearLimit = computed(() => this.length() >= COUNTER_FROM);
  /** Validation appears after a send attempt or when the limit is exceeded, never on an untouched empty chat. */
  protected readonly showValidation = computed(() => (this.attempted() || this.length() > MAX_LENGTH)
    && (!this.value().trim() || this.length() > MAX_LENGTH));
  protected readonly showSuggestions = computed(() => !this.historyLoading() && !this.messages().some(item => item.role === 'user'));

  constructor() {
    // Mobile keyboards shrink the visual viewport; the full-screen sheet follows it so the composer stays visible.
    const viewport = typeof window !== 'undefined' ? window.visualViewport : null;
    if (viewport) {
      const sync = () => this.viewportHeight.set(`${Math.round(viewport.height)}px`);
      viewport.addEventListener('resize', sync);
      this.destroyRef.onDestroy(() => viewport.removeEventListener('resize', sync));
    }
  }

  ngOnInit(): void { this.loadHistory(); }

  protected loadHistory(): void {
    if (this.historyLoading() || this.started() || this.resetting()) return;
    const generation = this.generation;
    this.historyLoading.set(true);
    this.historyError.set('');
    if (this.open()) this.focusTarget = 'field';
    if (this.open()) this.announcement.set('Recuperando conversación.');
    this.historyRequest = this.service.currentConversation().pipe(takeUntilDestroyed(this.destroyRef),
      finalize(() => this.historyLoading.set(false))).subscribe({
      next: page => {
        if (this.started() || generation !== this.generation) return;
        this.messages.update(messages => [messages[0], ...page.content.flatMap(item => [
          { id: this.nextId++, role: 'user' as const, text: item.question },
          { id: this.nextId++, role: 'assistant' as const, text: item.answer, historical: true },
        ])]);
        this.historyTruncated.set(page.hasNext);
        if (this.open()) this.announcement.set(page.content.length ? 'Conversación recuperada.' : 'Puedes iniciar una conversación.');
        this.scrollPending = 'bottom';
      },
      error: (error: Error) => {
        if (generation !== this.generation) return;
        this.historyError.set(error.message);
        if (this.open()) this.announcement.set(error.message);
      },
    });
  }

  /**
   * 04.4.1 New conversation. Resets directly (no confirmation dialog), cancels pending history and chat requests,
   * asks the backend for a new signed conversation id (same session cookie and account) and restores the welcome.
   */
  protected newConversation(): void {
    if (this.resetting()) return;
    this.generation++;
    this.historyRequest?.unsubscribe();
    // Abort the in-flight answer first so its response (and cookie) cannot land after the new conversation.
    const interrupted = this.loading();
    this.chatRequest?.unsubscribe();
    this.loading.set(false);
    this.pendingRoom.set(null);
    this.historyLoading.set(false);
    this.resetting.set(true);
    this.resetError.set('');
    this.announcement.set('Iniciando una nueva conversación.');
    this.service.newConversation().pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.resetting.set(false))).subscribe({
      next: () => {
        this.messages.set([WELCOME]);
        this.historyError.set('');
        this.historyTruncated.set(false);
        this.started.set(false);
        this.attempted.set(false);
        this.unseen.set(false);
        this.message.reset();
        this.resizePending = true;
        this.scrollPending = 'bottom';
        this.focusTarget = 'field';
        this.announcement.set('Nueva conversación iniciada.');
      },
      error: (error: Error) => {
        this.resetError.set(error.message);
        this.announcement.set(error.message);
        if (interrupted) this.messages.update(messages => messages.map((item, index) => index === messages.length - 1
          && item.role === 'user' ? { ...item, error: 'La consulta se interrumpió. Puedes reintentarla.' } : item));
      },
    });
  }

  ngAfterViewChecked(): void {
    if (this.focusTarget) {
      (this.focusTarget === 'field' ? this.field() : this.launcher())?.nativeElement.focus();
      this.focusTarget = null;
    }
    if (this.resizePending) { this.resizeField(); this.resizePending = false; }
    const history = this.history()?.nativeElement;
    if (this.scrollPending !== null && this.open() && history) {
      const bottom = history.scrollHeight - history.clientHeight;
      const answer = typeof this.scrollPending === 'number'
        ? history.querySelector<HTMLElement>(`[data-id="${this.scrollPending}"]`) : null;
      history.scrollTop = answer ? Math.min(bottom, answer.offsetTop - 12) : bottom;
      this.following = true;
      this.scrollPending = null;
    }
  }

  protected onScroll(): void {
    const history = this.history()?.nativeElement;
    if (!history) return;
    this.following = history.scrollHeight - history.scrollTop - history.clientHeight < FOLLOW_THRESHOLD;
    if (this.following) this.unseen.set(false);
  }

  protected jumpToLatest(): void {
    this.unseen.set(false);
    this.scrollPending = 'bottom';
  }

  protected onInput(): void { this.resizePending = true; }

  /** Grows the textarea with its content up to its CSS max-height (FIELD_MAX_HEIGHT fallback), then it scrolls internally. */
  private resizeField(): void {
    const field = this.field()?.nativeElement;
    if (!field) return;
    const max = parseFloat(getComputedStyle(field).maxHeight) || FIELD_MAX_HEIGHT;
    field.style.height = 'auto';
    field.style.height = `${Math.min(field.scrollHeight, max)}px`;
    field.style.overflowY = field.scrollHeight > max ? 'auto' : 'hidden';
  }

  protected toggle(): void {
    this.open.update(value => !value);
    this.announcement.set(this.open() && this.historyLoading() ? 'Recuperando conversación.' : '');
    this.focusTarget = this.open() ? 'field' : 'launcher';
    this.scrollPending = 'bottom';
    this.resizePending = true;
    this.unseen.set(false);
  }

  protected close(event?: Event): void {
    event?.stopPropagation();
    if (this.open()) this.toggle();
  }

  /** On phones the panel covers the page (see ai-chat.css), so Tab cycles inside it instead of reaching hidden content. */
  protected keepFocusInside(event: KeyboardEvent): void {
    if (event.key !== 'Tab' || !window.matchMedia?.('(max-width: 480px)').matches) return;
    const panel = event.currentTarget as HTMLElement;
    const focusable = Array.from(panel.querySelectorAll<HTMLElement>('button:not([disabled]), textarea, a[href], summary, [tabindex="0"]'))
      .filter(element => !element.closest('[hidden]') && !element.classList.contains('expand-toggle'));
    if (!focusable.length) return;
    const [first, last] = [focusable[0], focusable[focusable.length - 1]];
    if (event.shiftKey && document.activeElement === first) { event.preventDefault(); last.focus(); }
    else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus(); }
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
      event.preventDefault();
      this.send();
    }
  }

  protected send(): void {
    if (this.loading() || this.resetting()) return;
    this.message.markAsTouched();
    if (this.message.invalid) { this.attempted.set(true); return; }
    this.attempted.set(false);
    this.started.set(true);
    if (this.historyLoading()) {
      this.historyRequest?.unsubscribe();
      this.historyError.set('La recuperación anterior quedó pendiente para que puedas continuar. Tus conversaciones guardadas se conservan.');
    }
    const message: ChatMessage = { id: this.nextId++, role: 'user', text: this.message.value.trim() };
    this.messages.update(messages => [...messages, message]);
    this.message.reset();
    this.resizePending = true;
    this.request(message);
  }

  protected retry(message: ChatMessage): void {
    if (!this.loading() && message.error) this.request(message);
  }

  protected suggest(kind: 'hotels' | 'itinerary' | 'food'): void {
    if (this.loading()) return;
    this.message.setValue(kind === 'hotels' ? '¿Qué hoteles hay disponibles en Ica?'
      : kind === 'itinerary' ? 'Ayúdame a planear un itinerario de dos días en Ica'
      : '¿Qué platos típicos puedo probar en Ica?');
    this.focusTarget = 'field';
    this.resizePending = true;
    this.announcement.set('Pregunta sugerida en el campo. Puedes adaptarla antes de enviarla.');
  }

  /**
   * 04.4.4 «Reservar» on an availability card: echoes the choice and asks the backend for the usual confirmation card
   * (no text to type, no model call). One request at a time: while any answer is pending every button is disabled.
   */
  protected reserve(selection: AiRoomSelection): void {
    if (this.loading() || this.resetting() || !this.canBook()) return;
    this.started.set(true);
    if (this.historyLoading()) this.historyRequest?.unsubscribe();
    const message: ChatMessage = { id: this.nextId++, role: 'user', selection,
      text: `Reservar la habitación ${selection.roomNumber} en ${selection.hotelName} (${selection.checkIn} → ${selection.checkOut}, ${selection.guests} ${selection.guests === 1 ? 'huésped' : 'huéspedes'}).` };
    this.messages.update(messages => [...messages, message]);
    this.request(message);
  }

  private request(message: ChatMessage): void {
    const generation = this.generation;
    this.loading.set(true);
    this.pendingRoom.set(message.selection?.roomId ?? null);
    this.focusTarget = 'field';
    this.messages.update(messages => messages.map(item => item.id === message.id ? { ...item, error: undefined } : item));
    this.announcement.set(message.selection ? 'Preparando la confirmación de la reserva.' : 'IcaStay AI está preparando una respuesta.');
    this.scrollPending = 'bottom';
    this.unseen.set(false);
    const call = message.selection ? this.service.prepareRoom(message.selection) : this.service.chat(message.text);
    this.chatRequest = call.pipe(takeUntilDestroyed(this.destroyRef), finalize(() => {
      if (generation === this.generation) { this.loading.set(false); this.pendingRoom.set(null); }
    })).subscribe({
        next: response => {
          if (generation !== this.generation) return;
          const id = this.nextId++;
          this.messages.update(messages => messages.flatMap(item => item.id === message.id
            ? [item, { id, role: 'assistant' as const, text: response.answer, catalog: response.catalog,
              action: response.action, reservations: response.reservations, links: response.links, notice: !!message.selection }] : [item]));
          this.announcement.set(`IcaStay AI: ${response.answer}`);
          this.follow(id);
        },
        error: (error: Error) => {
          if (generation !== this.generation) return;
          this.messages.update(messages => messages.map(item => item.id === message.id ? { ...item, error: error.message } : item));
          this.announcement.set(error.message);
          this.follow('bottom');
        },
      });
  }

  /** Scrolls to new content only when the reader is following the conversation; otherwise offers a jump button. */
  private follow(target: 'bottom' | number): void {
    if (this.following || !this.open()) this.scrollPending = target;
    else this.unseen.set(true);
  }
}
