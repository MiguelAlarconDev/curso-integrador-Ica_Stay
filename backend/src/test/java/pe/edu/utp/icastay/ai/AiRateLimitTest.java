package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pe.edu.utp.icastay.ai.agent.AiTurnResolver;
import pe.edu.utp.icastay.ai.catalog.AiCatalogReader;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.ai.tools.AiToolReader;
import pe.edu.utp.icastay.hotel.HotelPage;
import pe.edu.utp.icastay.hotel.HotelView;
import tools.jackson.databind.json.JsonMapper;

/** 04.3: Groq 429 honours Retry-After without retries, and conversation criteria survive the failure. */
class AiRateLimitTest {
    record Reply(int status, String retryAfter, String body) {}
    final JsonMapper mapper = JsonMapper.builder().build();
    final ConcurrentLinkedQueue<Reply> replies = new ConcurrentLinkedQueue<>();
    final AtomicInteger calls = new AtomicInteger();
    HttpServer server;
    AiProperties properties;

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat", exchange -> {
            calls.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            var reply = replies.poll();
            if (reply.retryAfter() != null) exchange.getResponseHeaders().add("Retry-After", reply.retryAfter());
            byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        properties = new AiProperties(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "m",
                Duration.ofSeconds(2), Duration.ofSeconds(5), 256, 2);
    }

    @AfterEach void stop() { server.stop(0); }

    GroqClient groq(java.net.http.HttpClient http) {
        return new GroqClient(http, mapper, properties, "test-key", "openai/gpt-oss-120b", properties.baseUrl().resolve("/v1/chat"), true);
    }

    @Test void retryAfterIsParsedAndClamped() {
        var now = Instant.parse("2030-01-01T00:00:00Z");
        assertEquals(7, AbstractAiClient.retryAfterSeconds("7", now));
        assertEquals(3, AbstractAiClient.retryAfterSeconds("2.1", now));
        assertEquals(31, AbstractAiClient.retryAfterSeconds("Tue, 01 Jan 2030 00:00:30 GMT", now));
        assertEquals(AbstractAiClient.MAX_RETRY_SECONDS, AbstractAiClient.retryAfterSeconds("86400", now));
        assertEquals(AbstractAiClient.DEFAULT_RETRY_SECONDS, AbstractAiClient.retryAfterSeconds(null, now));
        assertEquals(AbstractAiClient.DEFAULT_RETRY_SECONDS, AbstractAiClient.retryAfterSeconds("pronto", now));
    }

    @Test void a429IsSurfacedWithRetryAfterAndTheCooldownAvoidsFurtherCalls() {
        replies.add(new Reply(429, "30", "{\"error\":{\"message\":\"rate secret\"}}"));
        try (var http = new AiConfiguration().ollamaHttpClient(properties)) {
            var client = groq(http);
            var first = assertThrows(AbstractAiClient.RateLimitedException.class, () -> client.chat("hola"));
            assertEquals(429, first.getStatusCode().value());
            assertEquals("30", first.getHeaders().getFirst("Retry-After"));
            assertFalse(first.getReason().contains("secret"));
            assertEquals(1, calls.get());
            // No automatic retry and no new provider call while the cooldown lasts.
            var second = assertThrows(AbstractAiClient.RateLimitedException.class, () -> client.chat("hola de nuevo"));
            assertTrue(second.retryAfterSeconds() <= 30 && second.retryAfterSeconds() >= 1);
            assertEquals(1, calls.get());
        }
    }

    @Test void criteriaFromAFailedTurnArePersistedAndVerifiedDataSurvivesA429() {
        var reader = mock(AiToolReader.class);
        var hotel = new HotelView(UUID.fromString("11111111-1111-4111-8111-111111111111"), "Oasis", "d", "a", "Ica");
        when(reader.search(any(), any(), anyInt(), anyInt())).thenReturn(new HotelPage(List.of(hotel), 0, 5, 1, 1));
        when(reader.hotel(hotel.id())).thenReturn(Optional.of(hotel));
        var tools = new AiCatalogTools(reader, mapper, Clock.fixed(Instant.parse("2030-01-02T01:00:00Z"), ZoneOffset.UTC));
        var history = mock(AiHistoryService.class);
        when(history.findActive(anyString(), anyString(), anyInt(), anyInt())).thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        var contexts = new AiConversationContextStore();
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        String owner = AnonymousOwnerReference.derive(session.secret());
        try (var http = new AiConfiguration().ollamaHttpClient(properties)) {
            var service = new AiChatService(groq(http), history, new AiCatalogTool(mock(AiCatalogReader.class)), tools, contexts,
                    new AiTurnResolver((pe.edu.utp.icastay.ai.agent.AiReservationAgent) null));
            // Round 0: the model calls availability with guests and a budget but no dates (MISSING_DATA); round 1: 429.
            replies.add(new Reply(200, null, AiToolConversationTest.call("a1", "check_availability",
                    "{\"city\":\"Paracas\",\"guests\":3,\"max_price_per_night\":180}")));
            replies.add(new Reply(429, "12", "{}"));
            var limited = assertThrows(AbstractAiClient.RateLimitedException.class, () -> service.chat(new AiChatRequest(
                    "Busco hotel en Paracas para 3 huéspedes con tope de 180 por noche, ¿qué me recomiendas?"), session));
            assertEquals("12", limited.getHeaders().getFirst("Retry-After"));
            var saved = contexts.find(owner, session.conversationId());
            assertEquals(3, saved.guests(), "Criteria saved although the provider failed");
            assertEquals(0, new BigDecimal("180").compareTo(saved.budgetPerNight()));
            assertTrue(saved.awaiting().contains("dates"));
            // Next turn: the missing dates are answered by Spring alone during the cooldown, without asking guests again.
            int before = calls.get();
            var dates = service.chat(new AiChatRequest("del 10 al 12 de enero"), session);
            assertEquals(before, calls.get(), "Resolved without the provider");
            assertFalse(dates.answer().contains("número de huéspedes"), dates.answer());
        }
    }
}
