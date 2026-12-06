package pe.edu.utp.icastay.ai.agent;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/** MongoDB store; transitions use findAndModify on (id, owner, conversation, user, status) for atomicity. */
@Component
public class MongoAiReservationActionStore implements AiReservationActionStore {
    private final MongoTemplate mongo;

    public MongoAiReservationActionStore(MongoTemplate mongo) { this.mongo = mongo; }

    @Override public void insert(AiReservationAction action) { mongo.insert(action); }

    @Override
    public Optional<AiReservationAction> find(String id, String owner, String conversationId, String userId) {
        return Optional.ofNullable(mongo.findOne(scope(id, owner, conversationId, userId), AiReservationAction.class));
    }

    @Override
    public Optional<AiReservationAction> claim(String id, String owner, String conversationId, String userId, Instant now) {
        var query = scope(id, owner, conversationId, userId).addCriteria(Criteria.where("status").is(AiReservationAction.Status.PENDING)
                .and("expiresAt").gt(now));
        return Optional.ofNullable(mongo.findAndModify(query, new Update().set("status", AiReservationAction.Status.EXECUTING)
                .set("executingAt", now), FindAndModifyOptions.options().returnNew(true), AiReservationAction.class));
    }

    @Override
    public Optional<AiReservationAction> reclaim(String id, String owner, String conversationId, String userId,
            Instant staleBefore, Instant now) {
        var query = scope(id, owner, conversationId, userId).addCriteria(Criteria.where("status").is(AiReservationAction.Status.EXECUTING)
                .and("executingAt").lt(staleBefore));
        return Optional.ofNullable(mongo.findAndModify(query, new Update().set("executingAt", now),
                FindAndModifyOptions.options().returnNew(true), AiReservationAction.class));
    }

    @Override
    public void finish(String id, AiReservationAction.Status status, String reservationId, String outcome, Instant now) {
        var update = new Update().set("status", status).set("completedAt", now).set("outcome", outcome);
        if (reservationId != null) update.set("reservationId", reservationId);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("status").is(AiReservationAction.Status.EXECUTING)),
                update, AiReservationAction.class);
    }

    @Override
    public void release(String id) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("status").is(AiReservationAction.Status.EXECUTING)),
                new Update().set("status", AiReservationAction.Status.PENDING).unset("executingAt"), AiReservationAction.class);
    }

    @Override
    public void supersede(String owner, String conversationId, String userId, String keepId) {
        mongo.updateMulti(Query.query(Criteria.where("ownerReference").is(owner).and("conversationId").is(conversationId)
                        .and("userId").is(userId).and("status").is(AiReservationAction.Status.PENDING).and("_id").ne(keepId)),
                new Update().set("status", AiReservationAction.Status.STALE).set("outcome", "SUPERSEDED"), AiReservationAction.class);
    }

    @Override
    public void expireConversation(String owner, String conversationId) {
        mongo.updateMulti(Query.query(Criteria.where("ownerReference").is(owner).and("conversationId").is(conversationId)
                        .and("status").is(AiReservationAction.Status.PENDING)),
                new Update().set("status", AiReservationAction.Status.STALE).set("outcome", "NEW_CONVERSATION"), AiReservationAction.class);
    }

    @Override
    public void recover(String id, String reservationId, Instant now) {
        mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("status")
                        .in(AiReservationAction.Status.PENDING, AiReservationAction.Status.EXECUTING)),
                new Update().set("status", AiReservationAction.Status.DONE).set("reservationId", reservationId)
                        .set("outcome", "RECOVERED").set("completedAt", now), AiReservationAction.class);
    }

    @Override
    public java.util.List<AiReservationAction> staleExecuting(Instant staleBefore, int limit) {
        return mongo.find(Query.query(Criteria.where("status").is(AiReservationAction.Status.EXECUTING)
                .and("executingAt").lt(staleBefore)).limit(limit), AiReservationAction.class);
    }

    @Override
    public boolean releaseStale(String id, Instant staleBefore) {
        return mongo.updateFirst(Query.query(Criteria.where("_id").is(id).and("status").is(AiReservationAction.Status.EXECUTING)
                        .and("executingAt").lt(staleBefore)),
                new Update().set("status", AiReservationAction.Status.PENDING).unset("executingAt"), AiReservationAction.class)
                .getModifiedCount() == 1;
    }

    static Query scope(String id, String owner, String conversationId, String userId) {
        if (id == null || owner == null || conversationId == null || userId == null) throw new IllegalArgumentException("Ámbito inválido");
        return Query.query(Criteria.where("_id").is(id).and("schemaVersion").is(AiReservationAction.SCHEMA_VERSION)
                .and("ownerReference").is(owner).and("conversationId").is(conversationId).and("userId").is(userId));
    }
}
