package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.IndexInfo;

/**
 * 04.4.3: the MongoDB action store against a real server (isolated instance 127.0.0.1:27028, random database
 * icastay_ai_test_*): atomic findAndModify transitions, scope isolation, recovery operations and indexes.
 */
@EnabledIfEnvironmentVariable(named = "ICASTAY_TEST_MONGODB_URI", matches = ".+")
class MongoAiReservationActionStoreIntegrationTest {
    private static MongoClient client;
    private static MongoTemplate mongo;
    private static String database;
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    private MongoAiReservationActionStore store;

    @BeforeAll static void connectOnlyToIsolatedDatabase() {
        mongo = isolatedTemplate();
    }

    /** Shared guard: never touches a development or production database. */
    static MongoTemplate isolatedTemplate() {
        if (mongo != null) return mongo;
        var uri = new ConnectionString(System.getenv("ICASTAY_TEST_MONGODB_URI"));
        if (!uri.getHosts().equals(List.of("127.0.0.1:27028"))
                || uri.getDatabase() == null || !uri.getDatabase().matches("icastay_ai_test_[a-zA-Z0-9_]+")) {
            throw new IllegalArgumentException("Tests requieren Mongo aislado en 127.0.0.1:27028 y base icastay_ai_test_*");
        }
        database = uri.getDatabase() + "_" + UUID.randomUUID().toString().replace("-", "");
        client = MongoClients.create(uri);
        mongo = new MongoTemplate(client, database);
        return mongo;
    }

    @AfterAll static void dropTestDatabase() {
        if (client != null) { try { client.getDatabase(database).drop(); } finally { client.close(); client = null; mongo = null; } }
    }

    @BeforeEach void clean() {
        mongo.dropCollection(AiReservationAction.class);
        store = new MongoAiReservationActionStore(mongo);
    }

    AiReservationAction action(String owner, String conversation, String user, AiReservationAction.Status status, Instant executingAt) {
        return new AiReservationAction(UUID.randomUUID().toString(), AiReservationAction.SCHEMA_VERSION, owner, conversation, user,
                AiReservationAction.Type.CREATE, status, UUID.randomUUID().toString(), "Oasis", UUID.randomUUID().toString(), "101",
                "2030-01-02", "2030-01-04", 2, "150.00", "300.00", "PEN", null, null, now, now.plusSeconds(600), executingAt, null,
                now.plus(Duration.ofDays(1)));
    }

    @Test void claimIsAtomicUnderConcurrencyAndScopedByOwnerConversationAndUser() throws Exception {
        var action = action("owner", "conv", "user", AiReservationAction.Status.PENDING, null);
        store.insert(action);
        // Same id with another owner, conversation or user: no match for find or claim.
        assertTrue(store.find(action.id(), "other", "conv", "user").isEmpty());
        assertTrue(store.find(action.id(), "owner", "other", "user").isEmpty());
        assertTrue(store.find(action.id(), "owner", "conv", "other").isEmpty());
        assertTrue(store.claim(action.id(), "owner", "conv", "other", now).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.find(action.id(), null, "conv", "user"));

        var pool = Executors.newFixedThreadPool(16);
        var start = new CountDownLatch(1);
        var results = new ArrayList<java.util.concurrent.Future<Boolean>>();
        for (int i = 0; i < 16; i++) results.add(pool.submit(() -> {
            start.await();
            return store.claim(action.id(), "owner", "conv", "user", now).isPresent();
        }));
        start.countDown();
        int winners = 0;
        for (var result : results) if (result.get(10, TimeUnit.SECONDS)) winners++;
        pool.shutdown();
        assertEquals(1, winners, "findAndModify lets exactly one request execute");
        var executing = store.find(action.id(), "owner", "conv", "user").orElseThrow();
        assertEquals(AiReservationAction.Status.EXECUTING, executing.status());
        assertEquals(now, executing.executingAt());

        // Expired cards cannot be claimed.
        var expired = action("owner", "conv", "user", AiReservationAction.Status.PENDING, null);
        store.insert(expired);
        assertTrue(store.claim(expired.id(), "owner", "conv", "user", now.plusSeconds(601)).isEmpty());
    }

    @Test void reclaimFinishReleaseAndRecoveryTransitions() {
        var running = action("o", "c", "u", AiReservationAction.Status.EXECUTING, now.minusSeconds(30));
        store.insert(running);
        assertTrue(store.reclaim(running.id(), "o", "c", "u", now.minusSeconds(120), now).isEmpty(), "Not stale yet");
        assertTrue(store.reclaim(running.id(), "o", "c", "u", now, now.plusSeconds(1)).isPresent(), "Stale: reclaimed once");
        assertTrue(store.reclaim(running.id(), "o", "c", "u", now, now.plusSeconds(2)).isEmpty(), "executingAt moved forward");

        store.finish(running.id(), AiReservationAction.Status.DONE, "r-1", "CREATED", now);
        var done = store.find(running.id(), "o", "c", "u").orElseThrow();
        assertEquals(AiReservationAction.Status.DONE, done.status());
        assertEquals("r-1", done.reservationId());
        store.finish(running.id(), AiReservationAction.Status.FAILED, null, "X", now);
        store.release(running.id());
        assertEquals(AiReservationAction.Status.DONE, store.find(running.id(), "o", "c", "u").orElseThrow().status(), "Final states never change");

        // Recovery: PENDING or EXECUTING → DONE; STALE stays STALE.
        var pending = action("o", "c", "u", AiReservationAction.Status.PENDING, null);
        var stale = action("o", "c", "u", AiReservationAction.Status.STALE, null);
        store.insert(pending); store.insert(stale);
        store.recover(pending.id(), "r-2", now);
        store.recover(stale.id(), "r-3", now);
        assertEquals("RECOVERED", store.find(pending.id(), "o", "c", "u").orElseThrow().outcome());
        assertEquals("r-2", store.find(pending.id(), "o", "c", "u").orElseThrow().reservationId());
        assertEquals(AiReservationAction.Status.STALE, store.find(stale.id(), "o", "c", "u").orElseThrow().status());
    }

    @Test void sweepSeesOnlyStaleExecutionsAndReleaseIsConditional() {
        var old = action("o1", "c1", "u1", AiReservationAction.Status.EXECUTING, now.minusSeconds(600));
        var fresh = action("o2", "c2", "u2", AiReservationAction.Status.EXECUTING, now);
        var idle = action("o3", "c3", "u3", AiReservationAction.Status.PENDING, null);
        store.insert(old); store.insert(fresh); store.insert(idle);
        var staleBefore = now.minusSeconds(120);
        assertEquals(List.of(old.id()), store.staleExecuting(staleBefore, 50).stream().map(AiReservationAction::id).toList());

        // A user reclaimed it meanwhile: the sweep must not release it.
        store.reclaim(old.id(), "o1", "c1", "u1", staleBefore, now);
        assertFalse(store.releaseStale(old.id(), staleBefore));
        assertEquals(AiReservationAction.Status.EXECUTING, store.find(old.id(), "o1", "c1", "u1").orElseThrow().status());
        assertTrue(store.releaseStale(old.id(), now.plusSeconds(1)));
        var released = store.find(old.id(), "o1", "c1", "u1").orElseThrow();
        assertEquals(AiReservationAction.Status.PENDING, released.status());
        assertNull(released.executingAt());
    }

    @Test void supersedeAndNewConversationOnlyTouchTheirScope() {
        var keep = action("o", "c", "u", AiReservationAction.Status.PENDING, null);
        var older = action("o", "c", "u", AiReservationAction.Status.PENDING, null);
        var otherUser = action("o", "c", "u2", AiReservationAction.Status.PENDING, null);
        var otherConversation = action("o", "c2", "u", AiReservationAction.Status.PENDING, null);
        for (var item : List.of(keep, older, otherUser, otherConversation)) store.insert(item);
        store.supersede("o", "c", "u", keep.id());
        assertEquals(AiReservationAction.Status.PENDING, store.find(keep.id(), "o", "c", "u").orElseThrow().status());
        assertEquals(AiReservationAction.Status.STALE, store.find(older.id(), "o", "c", "u").orElseThrow().status());
        assertEquals(AiReservationAction.Status.PENDING, store.find(otherUser.id(), "o", "c", "u2").orElseThrow().status());
        store.expireConversation("o", "c");
        assertEquals("NEW_CONVERSATION", store.find(keep.id(), "o", "c", "u").orElseThrow().outcome());
        assertEquals(AiReservationAction.Status.STALE, store.find(otherUser.id(), "o", "c", "u2").orElseThrow().status());
        assertEquals(AiReservationAction.Status.PENDING, store.find(otherConversation.id(), "o", "c2", "u").orElseThrow().status());
    }

    @Test void indexPlanIsAcceptedByTheServerWithTtl() {
        AiAgentIndexes.definitions().forEach((collection, indexes) -> indexes.forEach(index -> mongo.indexOps(collection).createIndex(index)));
        var actions = mongo.indexOps(AiReservationAction.COLLECTION).getIndexInfo();
        assertTrue(names(actions).containsAll(List.of("owner_conversation_user_status", "retain_until_ttl", "status_executing_at")), names(actions).toString());
        assertEquals(java.util.Optional.of(Duration.ZERO), actions.stream().filter(i -> i.getName().equals("retain_until_ttl")).findFirst().orElseThrow().getExpireAfter());
        var contexts = mongo.indexOps("ai_conversation_contexts").getIndexInfo();
        assertEquals(java.util.Optional.of(Duration.ZERO), contexts.stream().filter(i -> i.getName().equals("expires_at_ttl")).findFirst().orElseThrow().getExpireAfter());
        // The sweep query is served by the index (no collection scan).
        var plan = mongo.getCollection(AiReservationAction.COLLECTION).find(new org.bson.Document("status", "EXECUTING")
                .append("executingAt", new org.bson.Document("$lt", java.util.Date.from(now)))).explain().toJson();
        assertTrue(plan.contains("status_executing_at"), plan);
    }

    private static List<String> names(List<IndexInfo> indexes) { return indexes.stream().map(IndexInfo::getName).toList(); }
}
