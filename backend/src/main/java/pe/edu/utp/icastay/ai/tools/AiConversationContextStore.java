package pe.edu.utp.icastay.ai.tools;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

/**
 * Structured criteria per anonymous owner (derived from the signed AI cookie) and conversation id.
 * Persisted in MongoDB collection {@value AiConversationContextDocument#COLLECTION} with a 6 h expiry; reads always
 * filter by owner, conversation and expiresAt, so a forged conversation id never reaches another visitor's state.
 * A bounded in-memory copy serves as fallback when MongoDB is unavailable (and in unit tests without MongoDB).
 * No personal data, prices or availability are kept.
 */
@Component
public class AiConversationContextStore {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AiConversationContextStore.class);
    static final int MAX_ENTRIES = 5000;
    static final Duration TTL = Duration.ofHours(6);
    private record Entry(AiConversationContext context, Instant expiresAt) {}
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final MongoTemplate mongo;
    private final Clock clock;

    public AiConversationContextStore() { this(null, Clock.systemUTC()); }

    @Autowired
    public AiConversationContextStore(ObjectProvider<MongoTemplate> mongo) { this(mongo.getIfAvailable(), Clock.systemUTC()); }

    AiConversationContextStore(Clock clock) { this(null, clock); }

    AiConversationContextStore(MongoTemplate mongo, Clock clock) { this.mongo = mongo; this.clock = clock; }

    /** Compatibility for callers without an owner: in-memory only. */
    public AiConversationContext find(String conversationId) { return find(null, conversationId); }

    public void save(String conversationId, AiConversationContext context) { save(null, conversationId, context); }

    public AiConversationContext find(String owner, String conversationId) {
        if (conversationId == null) return AiConversationContext.EMPTY;
        var now = clock.instant();
        if (mongo != null && owner != null) {
            try {
                var document = mongo.findOne(scope(owner, conversationId).addCriteria(Criteria.where("expiresAt").gt(now)),
                        AiConversationContextDocument.class);
                if (document != null) return document.context();
            } catch (DataAccessException | IllegalArgumentException unavailable) {
                LOG.warn("AI_CONTEXT result=UNAVAILABLE operation=READ fallback=MEMORY");
            }
        }
        var entry = entries.get(key(owner, conversationId));
        if (entry == null) return AiConversationContext.EMPTY;
        if (!entry.expiresAt().isAfter(now)) {
            entries.remove(key(owner, conversationId), entry);
            return AiConversationContext.EMPTY;
        }
        return entry.context();
    }

    public void save(String owner, String conversationId, AiConversationContext context) {
        if (conversationId == null || context == null) return;
        var now = clock.instant();
        remember(key(owner, conversationId), context, now);
        if (mongo == null || owner == null) return;
        try {
            mongo.save(AiConversationContextDocument.of(owner, conversationId, context, now, now.plus(TTL)));
            LOG.info("AI_CONTEXT result=STORED");
        } catch (DataAccessException | IllegalArgumentException unavailable) {
            LOG.warn("AI_CONTEXT result=UNAVAILABLE operation=WRITE fallback=MEMORY");
        }
    }

    private void remember(String key, AiConversationContext context, Instant now) {
        if (entries.size() >= MAX_ENTRIES) entries.entrySet().removeIf(item -> item.getValue().expiresAt().isBefore(now));
        if (entries.size() >= MAX_ENTRIES && !entries.containsKey(key)) {
            // Evict the entry closest to expiry; bounded memory wins over keeping stale criteria.
            entries.entrySet().stream().min(java.util.Map.Entry.comparingByValue(java.util.Comparator.comparing(Entry::expiresAt)))
                    .ifPresent(oldest -> entries.remove(oldest.getKey(), oldest.getValue()));
        }
        entries.put(key, new Entry(context, now.plus(TTL)));
    }

    private static String key(String owner, String conversationId) { return (owner == null ? "-" : owner) + ":" + conversationId; }

    static Query scope(String owner, String conversationId) {
        return Query.query(Criteria.where("_id").is(AiConversationContextDocument.id(owner, conversationId))
                .and("ownerReference").is(owner).and("conversationId").is(conversationId)
                .and("schemaVersion").is(AiConversationContextDocument.SCHEMA_VERSION));
    }
}
