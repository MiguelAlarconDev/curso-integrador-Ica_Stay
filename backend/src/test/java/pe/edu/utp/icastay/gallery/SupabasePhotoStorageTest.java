package pe.edu.utp.icastay.gallery;

import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SupabasePhotoStorageTest {
    HttpServer server;
    SupabasePhotoStorage storage;
    int status;
    byte[] response;
    String method, path, auth, apiKey, upsert, mime;
    byte[] body;
    int calls;
    long delay;
    String key = "hotels/" + UUID.randomUUID() + "/" + UUID.randomUUID();

    @BeforeEach void setup() throws Exception {
        status = 200; response = "{}".getBytes();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls++; method = exchange.getRequestMethod(); path = exchange.getRequestURI().getPath();
            auth = exchange.getRequestHeaders().getFirst("Authorization");
            apiKey = exchange.getRequestHeaders().getFirst("apikey");
            upsert = exchange.getRequestHeaders().getFirst("x-upsert");
            mime = exchange.getRequestHeaders().getFirst("Content-Type");
            body = exchange.getRequestBody().readAllBytes();
            if (delay > 0) {
                try { Thread.sleep(delay); }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            }
            exchange.sendResponseHeaders(status, response.length);
            try (var out = exchange.getResponseBody()) { out.write(response); }
        });
        server.start();
        storage = new SupabasePhotoStorage("http://127.0.0.1:" + server.getAddress().getPort(),
                "test-only", HttpClient.newHttpClient(), Duration.ofSeconds(2));
    }
    @AfterEach void stop() { server.stop(0); }

    @ParameterizedTest @ValueSource(strings = {"hotels", "rooms"})
    void usesPrivateBucketExistingKeysAndNoOverwrite(String kind) throws Exception {
        key = kind + key.substring(key.indexOf('/'));
        byte[] png = PhotoValidatorTest.image("png", 2, 2);
        storage.store(key, png);
        assertEquals("POST", method); assertEquals("/storage/v1/object/icastay-photos/" + key, path);
        assertEquals("false", upsert); assertEquals("image/png", mime); assertArrayEquals(png, body);
        assertEquals("Bearer test-only", auth); assertEquals("test-only", apiKey);
        response = png; assertArrayEquals(png, storage.read(key));
        assertEquals("GET", method); assertEquals("/storage/v1/object/icastay-photos/" + key, path);
        response = "[]".getBytes(); storage.delete(key); storage.delete(key);
        assertEquals("DELETE", method); assertEquals("/storage/v1/object/icastay-photos", path);
        assertEquals("{\"prefixes\":[\"" + key + "\"]}", new String(body));
    }

    @Test void missingObjectIs404AndDeletionIsIdempotentButMissingBucketIsFailure() throws Exception {
        for (String error : List.of("{\"code\":\"NoSuchKey\"}", "{\"statusCode\":\"404\",\"message\":\"Object not found\"}")) {
            status = 400; response = error.getBytes();
            assertThrows(NoSuchFileException.class, () -> storage.read(key)); storage.delete(key);
        }
        status = 404; response = "{\"code\":\"NoSuchBucket\"}".getBytes();
        assertThrows(IOException.class, () -> storage.read(key));
        assertThrows(IOException.class, () -> storage.delete(key));
    }

    @ParameterizedTest @ValueSource(ints = {301, 400, 401, 403, 409, 429, 500, 503})
    void failuresAreNotRetriedOrCompensatedAndDoNotExposeRemoteBody(int code) {
        status = code; response = "secret-remote-error".getBytes();
        var error = assertThrows(IOException.class, () -> storage.store(key, new byte[]{1}));
        assertFalse(error.toString().contains("secret-remote-error")); assertEquals(1, calls);
        assertThrows(IOException.class, () -> storage.delete(key));
    }

    @Test void rejectsUnsafeKeysAndOversizedReads() {
        for (String invalid : List.of("../secret", "hotels/a/b", key + "?x=y", key + "\"")) {
            assertThrows(IOException.class, () -> storage.store(invalid, new byte[]{1}));
            assertThrows(IOException.class, () -> storage.read(invalid));
            assertThrows(IOException.class, () -> storage.delete(invalid));
        }
        assertEquals(0, calls);
        response = new byte[PhotoValidator.MAX_BYTES + 1];
        assertThrows(IOException.class, () -> storage.read(key));
    }

    @Test void providerSelectionAndCredentialsFailClosed() {
        var config = new PhotoStorageConfiguration();
        assertInstanceOf(LocalPhotoStorage.class, config.localPhotoStorage(System.getProperty("java.io.tmpdir")));
        assertInstanceOf(SupabasePhotoStorage.class, config.supabasePhotoStorage("https://example.supabase.co", "test-only"));
        assertThrows(IllegalArgumentException.class, () -> new SupabasePhotoStorage("https://example.supabase.co", ""));
        assertThrows(IllegalArgumentException.class, () -> new SupabasePhotoStorage("http://example.supabase.co", "test"));
        assertThrows(IllegalArgumentException.class, () -> new SupabasePhotoStorage("https://user:secret@example.com", "test"));
    }

    @Test void timeoutsAndInterruptionFailWithoutRetryOrCredentialLeak() {
        delay = 500;
        var limited = new SupabasePhotoStorage("http://127.0.0.1:" + server.getAddress().getPort(),
                "test-only", HttpClient.newHttpClient(), Duration.ofMillis(100));
        var error = assertThrows(IOException.class, () -> limited.read(key));
        assertFalse(error.toString().contains("test-only"));
        assertTrue(calls <= 1);
        Thread.currentThread().interrupt();
        try {
            assertThrows(IOException.class, () -> limited.read(key));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }

    @Test void springSelectsExactlyOneProviderAndRequiresSupabaseConfiguration() {
        var runner = new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(PhotoStorageConfiguration.class)
                .withPropertyValues("icastay.photos.root=" + System.getProperty("java.io.tmpdir"));
        runner.run(context -> {
            assertEquals(1, context.getBeansOfType(PhotoStorage.class).size());
            assertInstanceOf(LocalPhotoStorage.class, context.getBean(PhotoStorage.class));
        });
        runner.withPropertyValues("icastay.photos.provider=supabase", "icastay.photos.supabase-url=https://example.supabase.co",
                "icastay.photos.supabase-service-role-key=test-only").run(context -> {
            assertEquals(1, context.getBeansOfType(PhotoStorage.class).size());
            assertInstanceOf(SupabasePhotoStorage.class, context.getBean(PhotoStorage.class));
        });
        runner.withPropertyValues("icastay.photos.provider=supabase").run(context -> assertNotNull(context.getStartupFailure()));
        runner.withPropertyValues("icastay.photos.provider=typo").run(context -> assertTrue(context.getBeansOfType(PhotoStorage.class).isEmpty()));
    }
}
