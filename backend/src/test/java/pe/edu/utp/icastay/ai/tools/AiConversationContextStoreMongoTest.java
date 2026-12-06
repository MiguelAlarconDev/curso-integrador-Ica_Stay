package pe.edu.utp.icastay.ai.tools;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

/** 04.3: criteria persisted in MongoDB with expiry, scoped by owner and conversation, memory fallback on failure. */
class AiConversationContextStoreMongoTest {
    static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    static final String OWNER = "a".repeat(64), OTHER = "b".repeat(64), CONVERSATION = UUID.randomUUID().toString();
    final AiConversationContext context = new AiConversationContext("Ica", UUID.randomUUID(), "Oasis", "Ica", "2030-01-02",
            "2030-01-04", 4, new BigDecimal("200"), List.of("dates"),
            List.of(new AiConversationContext.Option(UUID.randomUUID(), "Oasis", "Ica")), null, null, "PRICE", null, null);

    @Test void savesWithTtlAndReadsOnlyTheOwnersActiveDocument() {
        var mongo = mock(MongoTemplate.class);
        var store = new AiConversationContextStore(mongo, Clock.fixed(NOW, ZoneOffset.UTC));
        store.save(OWNER, CONVERSATION, context);
        var saved = ArgumentCaptor.forClass(AiConversationContextDocument.class);
        verify(mongo).save(saved.capture());
        assertEquals(OWNER + ":" + CONVERSATION, saved.getValue().id());
        assertEquals(NOW.plus(AiConversationContextStore.TTL), saved.getValue().expiresAt());
        assertEquals("200", saved.getValue().budgetPerNight());
        assertEquals(context.options().getFirst().id(), saved.getValue().context().options().getFirst().id());

        when(mongo.findOne(any(Query.class), eq(AiConversationContextDocument.class))).thenReturn(saved.getValue());
        assertEquals(4, store.find(OWNER, CONVERSATION).guests());
        var query = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(query.capture(), eq(AiConversationContextDocument.class));
        var criteria = query.getValue().getQueryObject();
        assertEquals(OWNER, criteria.get("ownerReference"));
        assertEquals(CONVERSATION, criteria.get("conversationId"));
        assertTrue(criteria.containsKey("expiresAt"), "Expired documents are never read, even before the TTL monitor runs");

        // Another owner with the same conversation id: the scoped query finds nothing and memory is keyed by owner too.
        when(mongo.findOne(any(Query.class), eq(AiConversationContextDocument.class))).thenReturn(null);
        assertSame(AiConversationContext.EMPTY, store.find(OTHER, CONVERSATION));
    }

    @Test void mongoFailuresFallBackToMemory() {
        var mongo = mock(MongoTemplate.class);
        doThrow(new DataAccessResourceFailureException("down")).when(mongo).save(any());
        when(mongo.findOne(any(Query.class), eq(AiConversationContextDocument.class))).thenThrow(new DataAccessResourceFailureException("down"));
        var store = new AiConversationContextStore(mongo, Clock.fixed(NOW, ZoneOffset.UTC));
        store.save(OWNER, CONVERSATION, context);
        assertEquals("PRICE", store.find(OWNER, CONVERSATION).intent());
    }
}
