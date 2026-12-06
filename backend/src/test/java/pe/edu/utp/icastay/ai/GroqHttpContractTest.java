package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class GroqHttpContractTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void boundsActualResponseBytesAndReleasesCapacity(boolean chunked) throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/openai/v1/chat/completions", exchange -> {
            exchange.getRequestBody().readAllBytes();
            // A small answer with oversized unrelated metadata must also be rejected.
            byte[] result = (calls.getAndIncrement() == 0
                    ? "{\"choices\":[{\"message\":{\"content\":\"ok\"}}],\"extra\":\"" + "x".repeat(140000) + "\"}"
                    : "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, chunked ? 0 : result.length);
            try (var output = exchange.getResponseBody()) { output.write(result); }
            catch (java.io.IOException cancelled) { /* Client intentionally cancels oversized bodies. */ }
        });
        server.start();
        try {
            var properties = new AiProperties(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    "test-model", Duration.ofSeconds(2), Duration.ofSeconds(5), 1024, 1);
            try (var http = new AiConfiguration().ollamaHttpClient(properties)) {
                var client = new GroqClient(http, JsonMapper.builder().build(), properties, "test-key", "test-model", properties.baseUrl().resolve("/openai/v1/chat/completions"));
                var failure = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                        () -> client.chat("consulta"));
                assertEquals(502, failure.getStatusCode().value());
                assertEquals("ok", client.chat("consulta"));
            }
        } finally { server.stop(0); }
    }

    @Test
    void sendsConfiguredJsonToChatEndpoint() throws Exception {
        var captured = new AtomicReference<String>();
        var method = new AtomicReference<String>();
        var contentType = new AtomicReference<String>();
        var authorization = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/openai/v1/chat/completions", exchange -> {
            method.set(exchange.getRequestMethod());
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            captured.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] result = "{\"choices\":[{\"message\":{\"content\":\"No tengo datos verificados.\"}}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, result.length);
            try (var output = exchange.getResponseBody()) { output.write(result); }
        });
        server.start();
        try {
            var properties = new AiProperties(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    "test-model", Duration.ofSeconds(2), Duration.ofSeconds(5), 1024, 1);
            var mapper = JsonMapper.builder().build();
            try (var http = new AiConfiguration().ollamaHttpClient(properties)) {
                assertEquals(properties.connectTimeout(), http.connectTimeout().orElseThrow());
                assertEquals(java.net.http.HttpClient.Redirect.NEVER, http.followRedirects());
                var client = new GroqClient(http, mapper, properties, "test-key", "test-model", properties.baseUrl().resolve("/openai/v1/chat/completions"));
                assertEquals("No tengo datos verificados.", client.chat("¿Hoteles en Ica?", java.util.List.of(new OllamaContextTurn("password abc", "private"), new OllamaContextTurn("Hola", "Bienvenido"))));
            }
            var body = mapper.readTree(captured.get());
            assertEquals("POST", method.get());
            assertEquals("Bearer test-key", authorization.get());
            assertFalse(captured.get().contains("test-key"));
            assertFalse(body.has("tools"));
            assertFalse(body.has("user"));
            assertEquals("application/json", contentType.get());
            assertEquals("test-model", body.path("model").stringValue());
            assertFalse(body.path("stream").asBoolean(true));
            assertEquals(1024, body.path("max_completion_tokens").asInt());
            assertEquals(4, body.path("messages").size());
            assertFalse(captured.get().contains("private"));
            assertEquals("Hola", body.path("messages").get(1).path("content").stringValue());
            assertEquals("assistant", body.path("messages").get(2).path("role").stringValue());
            assertEquals("Bienvenido", body.path("messages").get(2).path("content").stringValue());
            assertEquals("system", body.path("messages").get(0).path("role").stringValue());
            assertTrue(body.path("messages").get(0).path("content").stringValue().startsWith(OllamaClient.SYSTEM_PROMPT));
            assertEquals("user", body.path("messages").get(1).path("role").stringValue());
            assertEquals("¿Hoteles en Ica?", body.path("messages").get(3).path("content").stringValue());
        } finally {
            server.stop(0);
        }
    }
}
