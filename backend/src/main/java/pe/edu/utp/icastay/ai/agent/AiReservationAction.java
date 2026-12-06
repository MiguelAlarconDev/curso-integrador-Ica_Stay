package pe.edu.utp.icastay.ai.agent;

import java.time.Instant;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.MongoId;

/**
 * A write operation prepared by the assistant and waiting for explicit confirmation. Bound to the anonymous AI
 * session owner, the conversation, the authenticated user and the exact operation (room, dates, guests, total).
 * The id is the confirmation token and the idempotency key: once DONE, repeating the confirmation returns the same
 * reservation. Amounts and identifiers are strings so the stored shape does not depend on driver codecs.
 */
@Document(collection = AiReservationAction.COLLECTION)
public record AiReservationAction(@MongoId(FieldType.STRING) String id, int schemaVersion, String ownerReference,
        String conversationId, String userId, Type type, Status status, String hotelId, String hotelName, String roomId,
        String roomNumber, String checkIn, String checkOut, Integer guests, String pricePerNight, String total,
        String currency, String reservationId, String outcome, Instant createdAt, Instant expiresAt, Instant executingAt,
        Instant completedAt, Instant retainUntil) {
    public static final String COLLECTION = "ai_reservation_actions";
    public static final int SCHEMA_VERSION = 1;

    public enum Type { CREATE, CANCEL }

    /** PENDING → EXECUTING → DONE | STALE | FAILED; EXECUTING → PENDING when a transient failure allows a retry. */
    public enum Status { PENDING, EXECUTING, DONE, STALE, FAILED }

    AiReservationAction with(Status next, String reservation, String result, Instant executing, Instant completed) {
        return new AiReservationAction(id, schemaVersion, ownerReference, conversationId, userId, type, next, hotelId,
                hotelName, roomId, roomNumber, checkIn, checkOut, guests, pricePerNight, total, currency,
                reservation == null ? reservationId : reservation, result == null ? outcome : result, createdAt, expiresAt,
                executing, completed, retainUntil);
    }

    @Override public String toString() { return "AiReservationAction[" + type + "," + status + "]"; }
}
