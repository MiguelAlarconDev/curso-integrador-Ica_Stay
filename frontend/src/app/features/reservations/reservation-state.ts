import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { DatePipe } from '@angular/common';
import { LucideCircleCheck, LucideCircleX, LucideClock, LucideTimer } from '@lucide/angular';
import { ReservationStatus, UserReservationView } from '../../core/models/reservation';
import { DsBadge, DsBadgeTone } from '../../shared/ui';

@Component({ selector: 'app-reservation-state', imports: [DatePipe, DsBadge, LucideCircleCheck, LucideCircleX, LucideClock, LucideTimer], changeDetection: ChangeDetectionStrategy.OnPush,
  styles: `:host { display: block; margin-top: var(--ds-space-2); font-size: var(--ds-text-sm); }
    .state { display: flex; flex-wrap: wrap; align-items: center; gap: var(--ds-space-2); margin: 0; }
    .raw { color: var(--ds-color-text-muted); font-size: var(--ds-text-xs); font-family: ui-monospace, monospace; }
    .note { display: flex; gap: var(--ds-space-2); align-items: flex-start; margin: var(--ds-space-2) 0 0; padding: var(--ds-space-2) var(--ds-space-3); border: 1px solid; border-radius: var(--ds-radius-md); }
    .note svg { flex: none; margin-top: 2px; }
    .note-error { background: var(--ds-color-danger-bg); border-color: var(--ds-color-danger-border); color: var(--ds-color-danger); }
    .note-info { background: var(--ds-color-warning-bg); border-color: var(--ds-color-warning-border); color: var(--ds-color-warning); }
    small { display: block; margin-top: var(--ds-space-2); color: var(--ds-color-text-muted); font-size: var(--ds-text-xs); }`,
  template: `<p class="state"><span class="visually-hidden">Estado:</span><ds-badge [tone]="tone()">
      @switch (reservation().status) { @case ('CONFIRMED') { <svg lucideCircleCheck [size]="14" aria-hidden="true" /> } @case ('PENDING_PAYMENT') { <svg lucideClock [size]="14" aria-hidden="true" /> } @default { <svg lucideCircleX [size]="14" aria-hidden="true" /> } }
      {{ labels[reservation().status] }}</ds-badge><span class="raw">({{ reservation().status }})</span></p>
    @if (reservation().holdExpired) { <p class="note note-error"><svg lucideTimer [size]="16" aria-hidden="true" />Retención vencida. El estado guardado sigue siendo PENDING_PAYMENT.</p> }
    @else if (reservation().status === 'PENDING_PAYMENT') { <p class="note note-info"><svg lucideClock [size]="16" aria-hidden="true" />Pendiente de pago; no es una reserva confirmada.</p> }
    <small>Consultado en el servidor: {{ reservation().evaluatedAt | date:'yyyy-MM-dd HH:mm:ss':'UTC' }} UTC.</small>`,
})
export class ReservationState {
  readonly reservation = input.required<UserReservationView>();
  protected readonly labels: Record<ReservationStatus, string> = {
    PENDING_PAYMENT: 'Pendiente de pago', CONFIRMED: 'Confirmada', CANCELLED: 'Cancelada', EXPIRED: 'Expirada',
  };
  private readonly tones: Record<ReservationStatus, DsBadgeTone> = { PENDING_PAYMENT: 'warning', CONFIRMED: 'success', CANCELLED: 'neutral', EXPIRED: 'danger' };
  protected readonly tone = computed<DsBadgeTone>(() => this.reservation().holdExpired ? 'danger' : this.tones[this.reservation().status]);
}
