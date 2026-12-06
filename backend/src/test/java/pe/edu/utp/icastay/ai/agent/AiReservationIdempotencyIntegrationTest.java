package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.reservation.CreateReservationRequest;
import pe.edu.utp.icastay.reservation.ReservationService;

/**
 * 04.4.3 against the real PostgreSQL schema (Flyway V5) and, when ICASTAY_TEST_MONGODB_URI points to the isolated test
 * MongoDB, the real MongoDB action store (otherwise the in-memory store with the same contract). Covers a process crash
 * between the SQL commit and the MongoDB update, restart recovery, concurrency, retries and clock skew.
 */
@SpringBootTest(properties = "icastay.security.jwt.secret=12345678901234567890123456789012")
class AiReservationIdempotencyIntegrationTest {
    /** Simulates the process dying: an Error is not handled by the agent, exactly like a JVM stop at that point. */
    static final class Crash extends Error { Crash() { super("simulated crash"); } }

    /** Delegating store that "crashes" right after the SQL commit, before MongoDB records the outcome. */
    static final class CrashingStore implements AiReservationActionStore {
        final AiReservationActionStore delegate;
        volatile boolean crashOnFinish = true;
        CrashingStore(AiReservationActionStore delegate) { this.delegate = delegate; }
        @Override public void insert(AiReservationAction a) { delegate.insert(a); }
        @Override public Optional<AiReservationAction> find(String i, String o, String c, String u) { return delegate.find(i, o, c, u); }
        @Override public Optional<AiReservationAction> claim(String i, String o, String c, String u, Instant n) { return delegate.claim(i, o, c, u, n); }
        @Override public Optional<AiReservationAction> reclaim(String i, String o, String c, String u, Instant s, Instant n) { return delegate.reclaim(i, o, c, u, s, n); }
        @Override public void finish(String i, AiReservationAction.Status s, String r, String out, Instant n) {
            if (crashOnFinish) throw new Crash();
            delegate.finish(i, s, r, out, n);
        }
        @Override public void release(String i) { delegate.release(i); }
        @Override public void supersede(String o, String c, String u, String k) { delegate.supersede(o, c, u, k); }
        @Override public void expireConversation(String o, String c) { delegate.expireConversation(o, c); }
        @Override public void recover(String i, String r, Instant n) { delegate.recover(i, r, n); }
        @Override public List<AiReservationAction> staleExecuting(Instant s, int l) { return delegate.staleExecuting(s, l); }
        @Override public boolean releaseStale(String i, Instant s) { return delegate.releaseStale(i, s); }
    }

    private static MongoClient client;
    private static MongoTemplate mongo;
    private static String database;

    @Autowired ReservationService reservations;
    @Autowired JdbcTemplate jdbc;
    AiReservationActionStore store;
    UUID guest, admin, hotel, room;
    AiReservationAgent.Actor actor;
    // Application clock four years ahead of PostgreSQL's created_at: the old timestamp heuristic could not match this.
    final Instant appNow = Instant.parse("2030-02-01T15:00:00Z");

    static AiReservationActionStore realStoreOrMemory() {
        String uri = System.getenv("ICASTAY_TEST_MONGODB_URI");
        if (uri == null || uri.isBlank()) return new InMemoryAiReservationActionStore();
        if (mongo == null) {
            var parsed = new ConnectionString(uri);
            if (!parsed.getHosts().equals(List.of("127.0.0.1:27028")) || parsed.getDatabase() == null
                    || !parsed.getDatabase().matches("icastay_ai_test_[a-zA-Z0-9_]+")) {
                throw new IllegalArgumentException("Tests requieren Mongo aislado en 127.0.0.1:27028 y base icastay_ai_test_*");
            }
            database = parsed.getDatabase() + "_" + UUID.randomUUID().toString().replace("-", "");
            client = MongoClients.create(parsed);
            mongo = new MongoTemplate(client, database);
        }
        mongo.dropCollection(AiReservationAction.class);
        return new MongoAiReservationActionStore(mongo);
    }

    @AfterAll static void dropMongo() {
        if (client != null) { try { client.getDatabase(database).drop(); } finally { client.close(); client = null; mongo = null; } }
    }

    @BeforeEach void setUp() {
        store = realStoreOrMemory();
        guest = user("USER"); admin = user("HOTEL_ADMIN");
        hotel = UUID.randomUUID(); room = UUID.randomUUID();
        jdbc.update("INSERT INTO hotels(id,admin_user_id,name,address,city) VALUES (?,?,'Oasis IT','Calle 1','Ica')", hotel, admin);
        jdbc.update("INSERT INTO rooms(id,hotel_id,number,capacity,price_per_night) VALUES (?,?,'101',2,150)", room, hotel);
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        actor = new AiReservationAgent.Actor(guest, "USER", AnonymousOwnerReference.derive(session.secret()), session.conversationId());
    }

    @AfterEach void cleanUp() {
        jdbc.update("DELETE FROM ai_reservation_operations WHERE guest_user_id = ?", guest);
        jdbc.update("DELETE FROM reservations WHERE room_id = ?", room);
        jdbc.update("DELETE FROM rooms WHERE id = ?", room);
        jdbc.update("DELETE FROM hotels WHERE id = ?", hotel);
        jdbc.update("DELETE FROM users WHERE id IN (?, ?)", guest, admin);
    }

    UUID user(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users(id,name,email,password_hash,role) VALUES (?,'Test',?,'unused',?)", id, id + "@example.test", role);
        return id;
    }

    AiReservationAgent agent(AiReservationActionStore with, Instant at) {
        return new AiReservationAgent(reservations, with, true, Clock.fixed(at, ZoneOffset.UTC));
    }

    AiReservationAction createCard(String total) {
        var action = new AiReservationAction(UUID.randomUUID().toString(), AiReservationAction.SCHEMA_VERSION, actor.owner(),
                actor.conversationId(), actor.userRef(), AiReservationAction.Type.CREATE, AiReservationAction.Status.PENDING,
                hotel.toString(), "Oasis IT", room.toString(), "101", "2030-03-10", "2030-03-12", 2, "150.00", total, "PEN",
                null, null, appNow, appNow.plus(AiReservationAgent.CONFIRMATION_TTL), null, null, appNow.plus(Duration.ofDays(1)));
        store.insert(action);
        return action;
    }

    AiReservationAction cancelCard(UUID reservationId) {
        var action = new AiReservationAction(UUID.randomUUID().toString(), AiReservationAction.SCHEMA_VERSION, actor.owner(),
                actor.conversationId(), actor.userRef(), AiReservationAction.Type.CANCEL, AiReservationAction.Status.PENDING,
                hotel.toString(), "Oasis IT", room.toString(), "101", "2030-03-10", "2030-03-12", 2, "150.00", "300.00", "PEN",
                reservationId.toString(), null, appNow, appNow.plus(AiReservationAgent.CONFIRMATION_TTL), null, null, appNow.plus(Duration.ofDays(1)));
        store.insert(action);
        return action;
    }

    int reservationsOfRoom() { return jdbc.queryForObject("SELECT count(*) FROM reservations WHERE room_id = ?", Integer.class, room); }
    AiReservationAction stored(AiReservationAction action) {
        return store.find(action.id(), actor.owner(), actor.conversationId(), actor.userRef()).orElseThrow();
    }

    @Test void migrationV5AddsTheUniqueKeyWithoutTouchingReservations() {
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM flyway_schema_history WHERE version = '5' AND success", Integer.class));
        var created = reservations.createQuoted(guest, new CreateReservationRequest(room, java.time.LocalDate.of(2030, 3, 10),
                java.time.LocalDate.of(2030, 3, 12), 2), new java.math.BigDecimal("300.00"), "PEN", UUID.randomUUID());
        var key = jdbc.queryForObject("SELECT action_id FROM ai_reservation_operations WHERE reservation_id = ?", UUID.class, created.id());
        assertThrows(DuplicateKeyException.class, () -> jdbc.update(
                "INSERT INTO ai_reservation_operations(action_id, operation, guest_user_id, reservation_id) VALUES (?, 'CREATE', ?, ?)",
                key, guest, created.id()));
        // Reservations created outside the assistant need no key (existing rows stay valid).
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_name = 'reservations' AND column_name LIKE 'ai_%'", Integer.class));
    }

    @Test void crashAfterSqlCommitBeforeMongoUpdateIsRecoveredByKeyAfterRestart() {
        var card = createCard("300.00");
        var crashing = new CrashingStore(store);
        assertThrows(Crash.class, () -> agent(crashing, appNow).confirm(card.id(), actor));
        assertEquals(1, reservationsOfRoom(), "PostgreSQL committed");
        assertEquals(AiReservationAction.Status.EXECUTING, stored(card).status(), "MongoDB never learned the outcome");

        // Restart: a new agent instance; the user presses again before the execution is considered stale.
        var restarted = agent(store, appNow.plusSeconds(5));
        var result = restarted.confirm(card.id(), actor);
        assertEquals(AiAgentData.Outcome.DONE, result.status());
        String reservationId = jdbc.queryForObject("SELECT id::text FROM reservations WHERE room_id = ?", String.class, room);
        assertEquals(reservationId, result.reservationId());
        assertEquals(AiReservationAction.Status.DONE, stored(card).status());
        assertEquals("RECOVERED", stored(card).outcome());
        assertEquals(AiAgentData.Outcome.DONE, restarted.confirm(card.id(), actor).status(), "Retries stay DONE");
        assertEquals(1, reservationsOfRoom(), "Never booked twice");
    }

    @Test void recoverySweepAfterRestartUsesOnlyThePersistentKey() {
        var committed = createCard("300.00");
        assertThrows(Crash.class, () -> agent(new CrashingStore(store), appNow).confirm(committed.id(), actor));
        // Clock skew: PostgreSQL timestamps far from the application clock in both directions do not matter.
        jdbc.update("UPDATE reservations SET created_at = '1999-01-01T00:00:00Z' WHERE room_id = ?", room);

        var sweeper = agent(store, appNow.plus(AiReservationAgent.STALE_EXECUTION).plusSeconds(1));
        assertEquals(1, sweeper.recoverStale());
        assertEquals(AiReservationAction.Status.DONE, stored(committed).status());
        assertNotNull(stored(committed).reservationId());

        jdbc.update("UPDATE reservations SET created_at = '2100-01-01T00:00:00Z' WHERE room_id = ?", room);
        assertEquals(AiAgentData.Outcome.DONE, sweeper.confirm(committed.id(), actor).status());
        assertEquals(1, reservationsOfRoom());
        assertEquals(0, sweeper.recoverStale(), "Nothing left to recover");
    }

    @Test void crashBeforeTheSqlCommitIsReleasedAndBooksExactlyOnce() {
        var card = createCard("300.00");
        // Claimed, then the process died before PostgreSQL committed anything.
        assertTrue(store.claim(card.id(), actor.owner(), actor.conversationId(), actor.userRef(), appNow).isPresent());
        assertEquals(0, agent(store, appNow.plusSeconds(30)).recoverStale(), "Not stale yet: never released early");
        var later = agent(store, appNow.plus(AiReservationAgent.STALE_EXECUTION).plusSeconds(1));
        assertEquals(1, later.recoverStale());
        assertEquals(AiReservationAction.Status.PENDING, stored(card).status(), "Not applied: confirmable again while valid");
        assertEquals(AiAgentData.Outcome.DONE, later.confirm(card.id(), actor).status());
        assertEquals(1, reservationsOfRoom());
    }

    @Test void concurrentConfirmationsAndReclaimRacesBookOnce() throws Exception {
        var card = createCard("300.00");
        var restarted = agent(store, appNow);
        var pool = Executors.newFixedThreadPool(8);
        var start = new CountDownLatch(1);
        var futures = new ArrayList<java.util.concurrent.Future<AiAgentData.Outcome>>();
        for (int i = 0; i < 8; i++) futures.add(pool.submit(() -> { start.await(); return restarted.confirm(card.id(), actor).status(); }));
        start.countDown();
        var outcomes = new ArrayList<AiAgentData.Outcome>();
        for (var future : futures) outcomes.add(future.get(30, TimeUnit.SECONDS));
        assertEquals(1, reservationsOfRoom(), outcomes.toString());
        assertTrue(outcomes.contains(AiAgentData.Outcome.DONE) && outcomes.stream().allMatch(o -> o == AiAgentData.Outcome.DONE
                || o == AiAgentData.Outcome.IN_PROGRESS), outcomes.toString());

        // Executions that bypass MongoDB's claim (e.g. a reclaim racing a slow original) are serialized by PostgreSQL.
        var key = UUID.randomUUID();
        var request = new CreateReservationRequest(room, java.time.LocalDate.of(2030, 4, 1), java.time.LocalDate.of(2030, 4, 3), 2);
        var direct = new ArrayList<java.util.concurrent.Future<UUID>>();
        var go = new CountDownLatch(1);
        for (int i = 0; i < 8; i++) direct.add(pool.submit(() -> { go.await();
            return reservations.createQuoted(guest, request, new java.math.BigDecimal("300.00"), "PEN", key).id(); }));
        go.countDown();
        var ids = new java.util.HashSet<UUID>();
        for (var future : direct) ids.add(future.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertEquals(1, ids.size(), "Same key, same reservation");
        assertEquals(2, reservationsOfRoom());
    }

    @Test void cancellationIsIdempotentAcrossCrashAndRetries() {
        var created = reservations.createQuoted(guest, new CreateReservationRequest(room, java.time.LocalDate.of(2030, 3, 10),
                java.time.LocalDate.of(2030, 3, 12), 2), new java.math.BigDecimal("300.00"), "PEN", UUID.randomUUID());
        var card = cancelCard(created.id());
        assertThrows(Crash.class, () -> agent(new CrashingStore(store), appNow).confirm(card.id(), actor));
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, created.id()));

        var restarted = agent(store, appNow.plusSeconds(5));
        assertEquals(AiAgentData.Outcome.DONE, restarted.confirm(card.id(), actor).status(), "Recovered, not 409");
        // Direct retry with the same key: same result, no conflict; another key on the cancelled reservation: 409.
        assertEquals("CANCELLED", reservations.cancelOwnPending(guest, created.id(), UUID.fromString(card.id())).status());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> reservations.cancelOwnPending(guest, created.id(), UUID.randomUUID())).getStatusCode().value());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM ai_reservation_operations WHERE reservation_id = ? AND operation = 'CANCEL'",
                Integer.class, created.id()));
    }

    @Test void aChangedPriceRollsBackTheKeyAndAnotherUserCannotUseIt() {
        var card = createCard("299.00");
        assertEquals(AiAgentData.Outcome.PRICE_CHANGED, agent(store, appNow).confirm(card.id(), actor).status());
        assertEquals(0, reservationsOfRoom());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM ai_reservation_operations WHERE action_id = ?", Integer.class,
                UUID.fromString(card.id())), "Same transaction: no key without the write");

        var applied = reservations.createQuoted(guest, new CreateReservationRequest(room, java.time.LocalDate.of(2030, 5, 1),
                java.time.LocalDate.of(2030, 5, 2), 1), new java.math.BigDecimal("150.00"), "PEN", UUID.fromString(card.id()));
        var stranger = user("USER");
        try {
            assertEquals(409, assertThrows(ResponseStatusException.class, () -> reservations.createQuoted(stranger,
                    new CreateReservationRequest(room, java.time.LocalDate.of(2030, 6, 1), java.time.LocalDate.of(2030, 6, 2), 1),
                    new java.math.BigDecimal("150.00"), "PEN", UUID.fromString(card.id()))).getStatusCode().value());
            assertEquals(1, reservationsOfRoom());
            assertNotNull(applied.id());
        } finally {
            jdbc.update("DELETE FROM users WHERE id = ?", stranger);
        }
    }
}
