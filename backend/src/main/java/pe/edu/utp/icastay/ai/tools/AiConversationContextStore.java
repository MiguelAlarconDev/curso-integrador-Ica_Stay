package pe.edu.utp.icastay.ai.tools;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Bounded in-memory criteria per signed conversation id. Lost on restart: the conversation then asks again.
 * No personal data, prices or availability are kept.
 */
@Component
public class AiConversationContextStore {
    static final int MAX_ENTRIES = 5000;
    static final Duration TTL = Duration.ofHours(6);
    private record Entry(AiConversationContext context, Instant expiresAt) {}
    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired public AiConversationContextStore() { this(Clock.systemUTC()); }
    AiConversationContextStore(Clock clock) { this.clock = clock; }

    public AiConversationContext find(String conversationId) {
        if (conversationId == null) return AiConversationContext.EMPTY;
        var entry = entries.get(conversationId);
        if (entry == null) return AiConversationContext.EMPTY;
        if (entry.expiresAt().isBefore(clock.instant())) {
            entries.remove(conversationId, entry);
            return AiConversationContext.EMPTY;
        }
        return entry.context();
    }

    public void save(String conversationId, AiConversationContext context) {
        if (conversationId == null || context == null) return;
        var now = clock.instant();
        if (entries.size() >= MAX_ENTRIES) entries.entrySet().removeIf(item -> item.getValue().expiresAt().isBefore(now));
        if (entries.size() >= MAX_ENTRIES && !entries.containsKey(conversationId)) {
            // Evict the entry closest to expiry; bounded memory wins over keeping stale criteria.
            entries.entrySet().stream().min(java.util.Map.Entry.comparingByValue(java.util.Comparator.comparing(Entry::expiresAt)))
                    .ifPresent(oldest -> entries.remove(oldest.getKey(), oldest.getValue()));
        }
        entries.put(conversationId, new Entry(context, now.plus(TTL)));
    }
}
