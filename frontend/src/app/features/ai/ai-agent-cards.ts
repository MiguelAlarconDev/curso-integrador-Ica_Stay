import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { finalize } from 'rxjs';
import { AiChatService } from '../../core/services/ai-chat.service';
import { AiActionCard, AiConfirmResult, AiLink, AiReservationItem } from '../../core/models/ai-chat';

const STATUS: Record<AiReservationItem['status'], string> = {
  PENDING_PAYMENT: 'Pendiente de pago', CONFIRMED: 'Pagada', CANCELLED: 'Cancelada', EXPIRED: 'Vencida',
};

/**
 * Reservation agent output: a confirmation card (the only way the assistant writes), the user's reservations and
 * in-app links to payment or history. Confirmation is one explicit button press, sent once.
 */
@Component({
  selector: 'app-ai-agent-cards', imports: [RouterLink, DatePipe],
  templateUrl: './ai-agent-cards.html', styleUrl: './ai-agent-cards.css', changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AiAgentCards {
  private readonly service = inject(AiChatService);
  private readonly destroyRef = inject(DestroyRef);
  readonly action = input<AiActionCard>();
  readonly reservations = input<AiReservationItem[]>();
  readonly links = input<AiLink[]>([]);
  protected readonly confirming = signal(false);
  protected readonly result = signal<AiConfirmResult | null>(null);
  protected readonly error = signal('');
  /** After a final outcome the card cannot be confirmed again (RETRY keeps it available). */
  protected readonly closed = computed(() => !!this.result() && this.result()!.status !== 'RETRY');
  protected readonly allLinks = computed(() => this.result()?.links.length ? this.result()!.links : this.links());
  protected readonly status = STATUS;

  protected confirm(): void {
    const action = this.action();
    if (!action || this.confirming() || this.closed()) return;
    this.confirming.set(true);
    this.error.set('');
    this.service.confirmAction(action.id).pipe(takeUntilDestroyed(this.destroyRef), finalize(() => this.confirming.set(false)))
      .subscribe({ next: result => this.result.set(result), error: (error: Error) => this.error.set(error.message) });
  }
}
