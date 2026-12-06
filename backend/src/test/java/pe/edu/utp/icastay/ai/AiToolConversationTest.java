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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import pe.edu.utp.icastay.ai.catalog.AiCatalogData;
import pe.edu.utp.icastay.ai.catalog.AiCatalogReader;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiConversationDocument;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.ai.tools.AiToolReader;
import pe.edu.utp.icastay.hotel.HotelPage;
import pe.edu.utp.icastay.hotel.HotelView;
import pe.edu.utp.icastay.room.RoomView;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reproduces the production QA conversation with a scripted Groq endpoint and the real tool loop. */
@ExtendWith(OutputCaptureExtension.class)
class AiToolConversationTest {
    static final UUID HOTEL = UUID.fromString("11111111-1111-4111-8111-111111111111");
    final JsonMapper mapper = JsonMapper.builder().build();

    static String call(String id, String name, String args) {
        return "{\"choices\":[{\"finish_reason\":\"tool_calls\",\"message\":{\"role\":\"assistant\",\"content\":null,\"tool_calls\":[{\"id\":\""
                + id + "\",\"type\":\"function\",\"function\":{\"name\":\"" + name + "\",\"arguments\":"
                + JsonMapper.builder().build().writeValueAsString(args) + "}}]}}]}";
    }
    static String text(String content) {
        return "{\"model\":\"openai/gpt-oss-120b\",\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"" + content + "\"}}]}";
    }

    @Test void searchTomorrowTwoNightsBudgetAndWholeStayPrice(CapturedOutput output) throws Exception {
        var replies = new ConcurrentLinkedQueue<String>();
        var requests = java.util.Collections.synchronizedList(new ArrayList<JsonNode>());
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/chat", exchange -> {
            requests.add(mapper.readTree(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
            byte[] body = replies.poll().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            try (var out = exchange.getResponseBody()) { out.write(body); }
        });
        server.start();
        var properties = new AiProperties(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                "m", Duration.ofSeconds(2), Duration.ofSeconds(5), 512, 1);
        try (var http = new AiConfiguration().ollamaHttpClient(properties)) {
            var groq = new GroqClient(http, mapper, properties, "test-key", "openai/gpt-oss-120b", properties.baseUrl().resolve("/v1/chat"), true);
            var reader = mock(AiToolReader.class);
            var hotel = new HotelView(HOTEL, "Oasis", "Hotel familiar", "Av. Angostura 1", "Ica");
            var cheap = new RoomView(UUID.randomUUID(), "101", "Doble", 2, new BigDecimal("150.00"), "PEN");
            var suite = new RoomView(UUID.randomUUID(), "301", "Suite", 2, new BigDecimal("320.00"), "PEN");
            when(reader.search(any(), any(), anyInt(), anyInt())).thenReturn(new HotelPage(List.of(hotel), 0, 5, 1, 1));
            when(reader.hotel(HOTEL)).thenReturn(Optional.of(hotel));
            when(reader.rooms(eq(HOTEL), any(), any(), any())).thenReturn(Optional.of(List.of(cheap, suite)));
            when(reader.availableRooms(eq(HOTEL), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(suite, cheap)));
            // 2030-01-02 01:00 UTC = 2030-01-01 20:00 in Lima: «mañana» is 2030-01-02, not 2030-01-03.
            var tools = new AiCatalogTools(reader, mapper, Clock.fixed(Instant.parse("2030-01-02T01:00:00Z"), ZoneOffset.UTC));
            var catalogReader = mock(AiCatalogReader.class);
            var history = mock(AiHistoryService.class);
            var stored = new ArrayList<AiConversationDocument>();
            when(history.findActive(anyString(), anyString(), eq(0), eq(5))).thenAnswer(invocation ->
                    new AiHistoryService.HistoryPage(true, List.copyOf(stored.reversed()), 0, 5, false));
            var service = new AiChatService(groq, history, new AiCatalogTool(catalogReader), tools, new AiConversationContextStore());
            var session = new AiSessionService("", false, "http://localhost:4200").create();
            java.util.function.BiFunction<String, String[], AiChatResponse> turn = (question, script) -> {
                replies.addAll(List.of(script));
                var response = service.chat(new AiChatRequest(question), session);
                stored.add(new AiConversationDocument(UUID.randomUUID().toString(), 1, session.conversationId(), "0".repeat(64),
                        question, response.answer(), response.source(), Instant.now(), Instant.now().plusSeconds(60)));
                return response;
            };

            var first = turn.apply("Busca un hotel en Ica para dos personas.", new String[] {
                    call("a1", "search_hotels", "{\"city\":\"Ica\",\"guests\":2}"), text("Encontré opciones.")});
            assertTrue(first.answer().contains("**Oasis** (Ica)"));
            assertTrue(first.answer().contains("indica: fechas de entrada y salida."), first.answer());
            assertFalse(first.answer().contains("número de huéspedes"), "Guests were already given");

            var second = turn.apply("Quiero viajar mañana y quedarme dos noches.", new String[] {
                    call("b1", "check_availability", "{\"city\":\"Ica\",\"check_in\":\"2030-01-02\",\"check_out\":\"2030-01-04\"}"),
                    text("Hay disponibilidad.")});
            String prompt2 = requests.get(2).path("messages").get(0).path("content").stringValue();
            assertTrue(prompt2.contains("Hoy en Perú (America/Lima) es 2030-01-01; mañana es 2030-01-02"));
            assertTrue(prompt2.contains("ciudad Ica") && prompt2.contains("2 huéspedes por habitación"));
            assertEquals(AiCatalogData.Availability.AVAILABLE, second.catalog().hotels().getFirst().availability());
            assertEquals("2030-01-02", second.catalog().checkIn());
            verify(reader).rooms(HOTEL, "2030-01-02", "2030-01-04", 2);

            var third = turn.apply("Mi presupuesto es de 200 soles la noche.", new String[] {
                    call("c1", "check_availability", "{\"max_price_per_night\":200}"), text("Filtré por presupuesto.")});
            assertTrue(third.answer().contains("Habitación 101"));
            assertFalse(third.answer().contains("320"), third.answer());

            var fourth = turn.apply("¿Cuánto me costaría toda la estancia?", new String[] {
                    call("d1", "calculate_price", "{\"room_id\":\"101\"}"),
                    call("d2", "calculate_price", "{}"),
                    text("El total es de 280 soles.")});
            String prompt4 = requests.get(requests.size() - 3).path("messages").get(0).path("content").stringValue();
            assertTrue(prompt4.contains("hotel seleccionado Oasis (hotel_id " + HOTEL + ")"), prompt4);
            assertTrue(prompt4.contains("presupuesto máximo 200 por noche"));
            assertFalse(prompt4.contains("150.00"), "Old prices are never carried in criteria");
            assertTrue(fourth.answer().contains("150.00 × 2 noches = **300.00 PEN**"), fourth.answer());
            assertFalse(fourth.answer().contains("280"), "Invented totals never reach the user");
            assertEquals(AiCatalogTools.SOURCE, fourth.source());
            // Invalid call recovered in the next generation; no tool_choice=none and no HTTP 400.
            var invalid = requests.get(requests.size() - 2).path("messages");
            assertTrue(invalid.get(invalid.size() - 1).path("content").stringValue().contains("identificador válido"));
            assertTrue(requests.stream().allMatch(request -> "auto".equals(request.path("tool_choice").stringValue())));
            assertTrue(output.getOut().contains("AI_TOOL name=calculate_price result=INVALID reason=INVALID_ID"));
            assertTrue(output.getOut().contains("AI_TOOL name=calculate_price result=OK"));
            assertFalse(output.getOut().contains("AI_PROVIDER_ERROR"));
            // History replay keeps questions but never the old verified prices.
            var replay = requests.get(requests.size() - 3).path("messages").toString();
            assertTrue(replay.contains("Mi presupuesto es de 200 soles la noche."));
            assertFalse(replay.contains("Habitación 101"));
            verifyNoInteractions(catalogReader);
        } finally { server.stop(0); }
    }
}
