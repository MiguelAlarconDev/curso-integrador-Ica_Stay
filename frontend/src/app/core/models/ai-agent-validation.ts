import { MAX_GUESTS } from './reservation';
import { AiActionCard, AiConfirmResult, AiLink, AiReservationItem } from './ai-chat';

const object = (value: unknown): value is Record<string, unknown> => !!value && typeof value === 'object' && !Array.isArray(value);
const text = (value: unknown, max: number): value is string => typeof value === 'string' && !!value.trim() && value.length <= max;
const uuid = (value: unknown): value is string => typeof value === 'string'
  && /^[\da-f]{8}-[\da-f]{4}-[\da-f]{4}-[\da-f]{4}-[\da-f]{12}$/i.test(value);
const date = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value)
  && Number.isFinite(Date.parse(value));
const amount = (value: unknown): value is string => typeof value === 'string' && /^\d{1,10}(?:\.\d{1,2})?$/.test(value);
const instant = (value: unknown): value is string => typeof value === 'string' && Number.isFinite(Date.parse(value));
const UUID_PART = '[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}';
/** In-app routes the assistant may link to; anything else is dropped. */
const ROUTE = new RegExp(`^(?:/login|/my-reservations|/my-reservations/${UUID_PART}|/hotels/${UUID_PART})$`, 'i');

export function readAiLinks(value: unknown): AiLink[] {
  if (!Array.isArray(value)) return [];
  return value.filter((link): link is AiLink => object(link) && text(link['label'], 40) && typeof link['path'] === 'string'
    && ROUTE.test(link['path'])).slice(0, 4);
}

export function readAiAction(value: unknown): AiActionCard | undefined {
  if (!object(value) || !uuid(value['id']) || (value['type'] !== 'CREATE' && value['type'] !== 'CANCEL')
    || !text(value['hotelName'], 180) || !text(value['roomNumber'], 40) || !date(value['checkIn']) || !date(value['checkOut'])
    || value['checkOut'] <= value['checkIn'] || !Number.isInteger(value['guests']) || Number(value['guests']) < 1
    || Number(value['guests']) > MAX_GUESTS || !Number.isInteger(value['nights']) || Number(value['nights']) < 1
    || !amount(value['pricePerNight']) || !amount(value['total']) || !/^[A-Z]{3}$/.test(String(value['currency']))
    || !instant(value['expiresAt']) || (value['type'] === 'CANCEL' && !uuid(value['reservationId']))) return undefined;
  return value as unknown as AiActionCard;
}

export function readAiReservations(value: unknown): AiReservationItem[] | undefined {
  if (!Array.isArray(value) || value.length > 5) return undefined;
  const valid = value.every(item => object(item) && uuid(item['id']) && text(item['hotelName'], 180) && text(item['roomNumber'], 40)
    && date(item['checkIn']) && date(item['checkOut']) && ['PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED', 'EXPIRED'].includes(String(item['status']))
    && amount(item['total']) && /^[A-Z]{3}$/.test(String(item['currency'])) && typeof item['holdExpired'] === 'boolean');
  return valid && value.length ? value as AiReservationItem[] : undefined;
}

export function readAiConfirmResult(value: unknown): AiConfirmResult | undefined {
  const outcomes = ['DONE', 'PRICE_CHANGED', 'UNAVAILABLE', 'IN_PROGRESS', 'STALE', 'REJECTED', 'EXPIRED', 'RETRY'];
  if (!object(value) || !outcomes.includes(String(value['status'])) || !text(value['message'], 400)
    || (value['reservationId'] !== undefined && !uuid(value['reservationId']))) return undefined;
  return { status: value['status'] as AiConfirmResult['status'], message: value['message'] as string,
    reservationId: value['reservationId'] as string | undefined,
    paymentDeadline: instant(value['paymentDeadline']) ? value['paymentDeadline'] as string : undefined,
    action: readAiAction(value['action']), links: readAiLinks(value['links']) };
}
