export interface AiChatResponse {
  answer: string; catalog?: AiCatalog; action?: AiActionCard; reservations?: AiReservationItem[]; links?: AiLink[];
}

/** Exact operation the user approves with a button; the backend revalidates it before writing. */
export interface AiActionCard {
  id: string; type: 'CREATE' | 'CANCEL'; hotelName: string; roomNumber: string; checkIn: string; checkOut: string;
  guests: number; nights: number; pricePerNight: string; total: string; currency: string; reservationId?: string; expiresAt: string;
}
export interface AiReservationItem {
  id: string; hotelName: string; roomNumber: string; checkIn: string; checkOut: string; guests: number;
  status: 'PENDING_PAYMENT' | 'CONFIRMED' | 'CANCELLED' | 'EXPIRED'; total: string; currency: string;
  expiresAt: string | null; holdExpired: boolean;
}
export interface AiLink { label: string; path: string; }
export type AiConfirmOutcome = 'DONE' | 'PRICE_CHANGED' | 'UNAVAILABLE' | 'IN_PROGRESS' | 'STALE' | 'REJECTED' | 'EXPIRED' | 'RETRY';
export interface AiConfirmResult {
  status: AiConfirmOutcome; message: string; reservationId?: string; paymentDeadline?: string; action?: AiActionCard; links: AiLink[];
}

export interface AiCatalog {
  checkedAt: string;
  checkIn: string | null;
  checkOut: string | null;
  guests: number | null;
  roomsRequested: boolean;
  hotels: AiHotelCard[];
}
export interface AiHotelCard {
  id: string;
  name: string;
  city: string;
  availability: 'UNKNOWN' | 'AVAILABLE' | 'UNAVAILABLE';
  rooms: { number: string; capacity: number; pricePerNight: string; currency: string }[];
}

export interface AiExchange {
  question: string;
  answer: string;
  createdAt: string;
  expiresAt: string;
}

export interface AiConversationPage {
  conversationId: string | null;
  content: AiExchange[];
  page: number;
  size: number;
  hasNext: boolean;
}
