package pe.edu.utp.icastay.ai.agent;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Same contract as the MongoDB store, with atomic map operations. For tests and local runs without MongoDB only. */
public class InMemoryAiReservationActionStore implements AiReservationActionStore {
    private final Map<String, AiReservationAction> actions = new ConcurrentHashMap<>();

    @Override public void insert(AiReservationAction action) {
        if (actions.putIfAbsent(action.id(), action) != null) throw new IllegalStateException("duplicado");
    }

    @Override
    public Optional<AiReservationAction> find(String id, String owner, String conversationId, String userId) {
        return Optional.ofNullable(actions.get(id)).filter(action -> owner.equals(action.ownerReference())
                && conversationId.equals(action.conversationId()) && userId.equals(action.userId()));
    }

    @Override
    public Optional<AiReservationAction> claim(String id, String owner, String conversationId, String userId, Instant now) {
        return transition(id, owner, conversationId, userId, action -> action.status() == AiReservationAction.Status.PENDING
                && action.expiresAt().isAfter(now), action -> action.with(AiReservationAction.Status.EXECUTING, null, null, now, null));
    }

    @Override
    public Optional<AiReservationAction> reclaim(String id, String owner, String conversationId, String userId,
            Instant staleBefore, Instant now) {
        return transition(id, owner, conversationId, userId, action -> action.status() == AiReservationAction.Status.EXECUTING
                && action.executingAt() != null && action.executingAt().isBefore(staleBefore),
                action -> action.with(AiReservationAction.Status.EXECUTING, null, null, now, null));
    }

    @Override
    public void finish(String id, AiReservationAction.Status status, String reservationId, String outcome, Instant now) {
        actions.computeIfPresent(id, (key, action) -> action.status() == AiReservationAction.Status.EXECUTING
                ? action.with(status, reservationId, outcome, action.executingAt(), now) : action);
    }

    @Override
    public void release(String id) {
        actions.computeIfPresent(id, (key, action) -> action.status() == AiReservationAction.Status.EXECUTING
                ? action.with(AiReservationAction.Status.PENDING, null, null, null, null) : action);
    }

    @Override
    public void supersede(String owner, String conversationId, String userId, String keepId) {
        actions.replaceAll((key, action) -> !key.equals(keepId) && action.status() == AiReservationAction.Status.PENDING
                && owner.equals(action.ownerReference()) && conversationId.equals(action.conversationId())
                && userId.equals(action.userId()) ? action.with(AiReservationAction.Status.STALE, null, "SUPERSEDED", null, null) : action);
    }

    @Override
    public void expireConversation(String owner, String conversationId) {
        actions.replaceAll((key, action) -> action.status() == AiReservationAction.Status.PENDING
                && owner.equals(action.ownerReference()) && conversationId.equals(action.conversationId())
                ? action.with(AiReservationAction.Status.STALE, null, "NEW_CONVERSATION", null, null) : action);
    }

    @Override
    public void recover(String id, String reservationId, Instant now) {
        actions.computeIfPresent(id, (key, action) -> action.status() == AiReservationAction.Status.PENDING
                || action.status() == AiReservationAction.Status.EXECUTING
                ? action.with(AiReservationAction.Status.DONE, reservationId, "RECOVERED", action.executingAt(), now) : action);
    }

    @Override
    public java.util.List<AiReservationAction> staleExecuting(Instant staleBefore, int limit) {
        return actions.values().stream().filter(action -> action.status() == AiReservationAction.Status.EXECUTING
                && action.executingAt() != null && action.executingAt().isBefore(staleBefore)).limit(limit).toList();
    }

    @Override
    public boolean releaseStale(String id, Instant staleBefore) {
        var released = new boolean[1];
        actions.computeIfPresent(id, (key, action) -> {
            if (action.status() != AiReservationAction.Status.EXECUTING || action.executingAt() == null
                    || !action.executingAt().isBefore(staleBefore)) return action;
            released[0] = true;
            return action.with(AiReservationAction.Status.PENDING, null, null, null, null);
        });
        return released[0];
    }

    private Optional<AiReservationAction> transition(String id, String owner, String conversationId, String userId,
            java.util.function.Predicate<AiReservationAction> allowed,
            java.util.function.UnaryOperator<AiReservationAction> next) {
        var result = new AiReservationAction[1];
        actions.computeIfPresent(id, (key, action) -> {
            if (!owner.equals(action.ownerReference()) || !conversationId.equals(action.conversationId())
                    || !userId.equals(action.userId()) || !allowed.test(action)) return action;
            result[0] = next.apply(action);
            return result[0];
        });
        return Optional.ofNullable(result[0]).filter(Objects::nonNull);
    }
}
