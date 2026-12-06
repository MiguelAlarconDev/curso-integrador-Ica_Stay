import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { AiCatalog, AiHotelCard, AiRoomSelection } from '../../core/models/ai-chat';

type Room = AiHotelCard['rooms'][number];

@Component({
  selector: 'app-ai-catalog-cards', imports: [RouterLink, DatePipe],
  templateUrl: './ai-catalog-cards.html', styleUrl: './ai-catalog-cards.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AiCatalogCards {
  readonly catalog = input.required<AiCatalog>();
  /** 04.4.4: a guest (USER) session; others get a login link instead of the button. */
  readonly canBook = input(false);
  /** The chat is answering: every «Reservar» is disabled so a card is never requested twice. */
  readonly busy = input(false);
  /** Room whose card is being prepared (button label). */
  readonly pendingRoom = input<string | null>(null);
  readonly book = output<AiRoomSelection>();

  /** Only rooms verified as available for dated criteria, with a real id, can be booked from the card. */
  protected bookable(hotel: AiHotelCard, room: Room): boolean {
    const catalog = this.catalog();
    return hotel.availability === 'AVAILABLE' && !!room.id && !!catalog.checkIn && !!catalog.checkOut && !!catalog.guests;
  }

  /** Login returns to the hotel page with the same stay (existing booking return contract). */
  protected loginQuery(hotel: AiHotelCard) {
    const { checkIn, checkOut, guests } = this.catalog();
    return { returnUrl: `/hotels/${hotel.id}?${new URLSearchParams({ checkIn: checkIn!, checkOut: checkOut!, guests: String(guests) })}` };
  }

  protected reserve(hotel: AiHotelCard, room: Room): void {
    const { checkIn, checkOut, guests } = this.catalog();
    if (this.busy() || !this.bookable(hotel, room)) return;
    this.book.emit({ hotelId: hotel.id, roomId: room.id!, checkIn: checkIn!, checkOut: checkOut!, guests: guests!,
      hotelName: hotel.name, roomNumber: room.number });
  }
}
