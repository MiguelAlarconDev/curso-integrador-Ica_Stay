package pe.edu.utp.icastay.ai.agent;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexDefinition;

/**
 * Deployment plan only (auto-index-creation=false), like AiHistoryIndexes. Reads already filter by expiry, so
 * correctness never depends on the TTL monitor; the TTL indexes only remove old documents.
 */
public final class AiAgentIndexes {
    private AiAgentIndexes() {}

    /** Collection name → indexes. */
    public static Map<String, List<IndexDefinition>> definitions() {
        return Map.of(
                "ai_conversation_contexts", List.of(
                        new Index().on("expiresAt", Direction.ASC).expire(Duration.ZERO).named("expires_at_ttl")),
                AiReservationAction.COLLECTION, List.of(
                        new Index().on("ownerReference", Direction.ASC).on("conversationId", Direction.ASC)
                                .on("userId", Direction.ASC).on("status", Direction.ASC).named("owner_conversation_user_status"),
                        new Index().on("retainUntil", Direction.ASC).expire(Duration.ZERO).named("retain_until_ttl"),
                        // 04.4.3 recovery sweep of EXECUTING actions.
                        new Index().on("status", Direction.ASC).on("executingAt", Direction.ASC).named("status_executing_at")));
    }
}
