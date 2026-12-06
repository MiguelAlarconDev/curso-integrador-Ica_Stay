package pe.edu.utp.icastay.ai.agent;

import java.time.Instant;
import java.util.Optional;

/**
 * Persistent confirmations. Every lookup is scoped by id, session owner, conversation and user, so a token copied to
 * another browser, conversation or account matches nothing. State transitions are atomic compare-and-set operations:
 * at most one request executes a confirmation.
 */
public interface AiReservationActionStore {
    void insert(AiReservationAction action);

    Optional<AiReservationAction> find(String id, String owner, String conversationId, String userId);

    /** PENDING and not expired → EXECUTING. Empty when another request won or the state does not allow it. */
    Optional<AiReservationAction> claim(String id, String owner, String conversationId, String userId, Instant now);

    /** EXECUTING since before {@code staleBefore} → EXECUTING again (crash recovery). */
    Optional<AiReservationAction> reclaim(String id, String owner, String conversationId, String userId, Instant staleBefore, Instant now);

    /** EXECUTING → final status. */
    void finish(String id, AiReservationAction.Status status, String reservationId, String outcome, Instant now);

    /** EXECUTING → PENDING after a transient failure, so the same confirmation can be retried. */
    void release(String id);

    /** Other PENDING proposals of the same conversation and user → STALE: only the newest card is confirmable. */
    void supersede(String owner, String conversationId, String userId, String keepId);

    /** Every PENDING action of a conversation → STALE (the user started a new conversation). Nothing is deleted. */
    void expireConversation(String owner, String conversationId);

    /**
     * 04.4.3 recovery: PENDING or EXECUTING → DONE when PostgreSQL shows the operation was committed under this action
     * id. Used when the process stopped between the SQL commit and the MongoDB update.
     */
    void recover(String id, String reservationId, Instant now);

    /** Internal sweep only (never exposed to users): EXECUTING actions older than {@code staleBefore}. */
    java.util.List<AiReservationAction> staleExecuting(Instant staleBefore, int limit);

    /** EXECUTING since before {@code staleBefore} → PENDING (not applied in PostgreSQL); false if it changed meanwhile. */
    boolean releaseStale(String id, Instant staleBefore);
}
