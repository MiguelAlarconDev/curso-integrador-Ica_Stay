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
  /** id: real room id (04.4.4), used only to ask the backend to prepare a confirmation card; it is verified again. */
  rooms: { id?: string; number: string; capacity: number; pricePerNight: string; currency: string }[];
}
/** 04.4.4 Room pressed on an availability card. Names are for the local echo only; the backend uses the ids. */
export interface AiRoomSelection {
  hotelId: string; roomId: string; checkIn: string; checkOut: string; guests: number; hotelName: string; roomNumber: string;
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
