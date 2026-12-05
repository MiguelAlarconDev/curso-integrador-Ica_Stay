/** FIX-07: maximum guests per reservation (backend ReservationLimits.MAX_GUESTS); room capacity may lower it. */
export const MAX_GUESTS = 4;
export const GUEST_OPTIONS = Array.from({ length: MAX_GUESTS }, (_, index) => index + 1);
/** Highest guest count bookable in a room: never above MAX_GUESTS nor above its capacity. */
export const maxGuestsFor = (capacity: number) => Math.max(0, Math.min(MAX_GUESTS, Math.floor(capacity)));

export interface CreateReservationRequest { roomId: string; checkIn: string; checkOut: string; guests: number; }
export interface ReservationView extends CreateReservationRequest {
  id: string; guestUserId: string; status: string; expiresAt: string | null;
  nightlyPriceSnapshot: number; totalAmount: number; currency: string;
}

export type ReservationStatus = 'PENDING_PAYMENT' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED';
export interface UserReservationView extends Omit<ReservationView, 'guestUserId' | 'status'> {
  hotelId: string; hotelName: string; roomNumber: string; status: ReservationStatus;
  createdAt: string; evaluatedAt: string; holdExpired: boolean;
}
export interface UserReservationPage {
  content: UserReservationView[]; page: number; size: number; totalElements: number; totalPages: number;
}
