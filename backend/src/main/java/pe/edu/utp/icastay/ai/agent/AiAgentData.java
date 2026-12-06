package pe.edu.utp.icastay.ai.agent;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/** Response payloads of the reservation agent. Built only from service data, never from model text. */
public final class AiAgentData {
    private AiAgentData() {}

    /** Confirmation card: the exact operation the user is asked to approve. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ActionCard(String id, AiReservationAction.Type type, String hotelName, String roomNumber,
            String checkIn, String checkOut, Integer guests, Long nights, String pricePerNight, String total,
            String currency, String reservationId, Instant expiresAt) {
        static ActionCard of(AiReservationAction action) {
            Long nights = action.checkIn() == null ? null : java.time.temporal.ChronoUnit.DAYS.between(
                    java.time.LocalDate.parse(action.checkIn()), java.time.LocalDate.parse(action.checkOut()));
            return new ActionCard(action.id(), action.type(), action.hotelName(), action.roomNumber(), action.checkIn(),
                    action.checkOut(), action.guests(), nights, action.pricePerNight(), action.total(), action.currency(),
                    action.type() == AiReservationAction.Type.CANCEL ? action.reservationId() : null, action.expiresAt());
        }
    }

    /** One of the user's reservations. */
    public record Reservation(String id, String hotelName, String roomNumber, String checkIn, String checkOut, int guests,
            String status, String total, String currency, Instant expiresAt, boolean holdExpired) {}

    /** Allowlisted in-app navigation; the frontend validates the path again. */
    public record Link(String label, String path) {
        static Link payment(String reservationId) { return new Link("Ir al pago", "/my-reservations/" + reservationId); }
        static Link detail(String reservationId) { return new Link("Ver reserva", "/my-reservations/" + reservationId); }
        static Link history() { return new Link("Mis reservas", "/my-reservations"); }
        static Link login() { return new Link("Iniciar sesión", "/login"); }
        static Link hotel(String hotelId) { return new Link("Ver hotel", "/hotels/" + hotelId); }
    }

    /** Result of POST /api/v1/ai/actions/{id}/confirm. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ConfirmResult(Outcome status, String message, String reservationId, Instant paymentDeadline,
            ActionCard action, List<Link> links) {
        public ConfirmResult { links = links == null ? List.of() : List.copyOf(links); }
    }

    public enum Outcome {
        DONE(200), PRICE_CHANGED(409), UNAVAILABLE(409), IN_PROGRESS(409), STALE(409), REJECTED(409), EXPIRED(410),
        RETRY(503);
        public final int http;
        Outcome(int http) { this.http = http; }
    }
}
