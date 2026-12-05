package pe.edu.utp.icastay.gallery;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.ByteBuffer;
import java.nio.file.NoSuchFileException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Flow;
import tools.jackson.databind.json.JsonMapper;

/** Private objects are served only through the existing authorized backend routes. */
public final class SupabasePhotoStorage implements PhotoStorage {
    private static final String BUCKET = "icastay-photos";
    private static final String UUID = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}";
    private final URI base;
    private final String secret;
    private final HttpClient client;
    private final Duration timeout;
    private final JsonMapper json = JsonMapper.builder().build();

    public SupabasePhotoStorage(String url, String secret) {
        this(url, secret, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NEVER).build(), Duration.ofSeconds(30));
        if (!"https".equals(base.getScheme())) throw new IllegalArgumentException("Supabase URL requires HTTPS");
    }

    // Separate transport for isolated HTTP tests; production always requires HTTPS.
    SupabasePhotoStorage(String url, String secret, HttpClient client, Duration timeout) {
        try {
            base = URI.create(url.replaceAll("/+$", ""));
            if (base.getHost() == null || base.getUserInfo() != null || base.getQuery() != null
                    || base.getFragment() != null || !base.getPath().isEmpty()) throw new IllegalArgumentException();
        } catch (RuntimeException error) { throw new IllegalArgumentException("Invalid Supabase project URL"); }
        if (secret == null || secret.isBlank() || secret.contains("\r") || secret.contains("\n")) {
            throw new IllegalArgumentException("Supabase backend service role key is required");
        }
        this.secret = secret; this.client = client; this.timeout = timeout;
    }

    private HttpRequest.Builder request(String path, String key) throws IOException {
        if (key == null || !key.matches("(hotels|rooms)/" + UUID + "/" + UUID)) throw new IOException("Invalid storage key");
        return HttpRequest.newBuilder(URI.create(base + "/storage/v1/" + path)).timeout(timeout)
                .header("apikey", secret).header("Authorization", "Bearer " + secret);
    }

    @Override public void store(String key, byte[] content) throws IOException {
        if (content == null || content.length == 0 || content.length > PhotoValidator.MAX_BYTES) throw new IOException("Invalid photo size");
        // PhotoValidator has already decoded the image; retain its format in Storage metadata.
        String mime = content[0] == (byte) 0x89 ? "image/png" : content[0] == (byte) 0xff ? "image/jpeg" : "image/webp";
        var response = send(request("object/" + BUCKET + "/" + key, key)
                .header("Content-Type", mime).header("x-upsert", "false")
                .POST(HttpRequest.BodyPublishers.ofByteArray(content)).build(), 16384);
        requireSuccess(response);
        // Never retry or delete on uncertain upload failure: the key might already exist.
    }

    @Override public byte[] read(String key) throws IOException {
        var response = send(request("object/" + BUCKET + "/" + key, key).GET().build(), PhotoValidator.MAX_BYTES);
        if (missingObject(response)) throw new NoSuchFileException(key);
        requireSuccess(response);
        return response.body();
    }

    @Override public void delete(String key) throws IOException {
        var response = send(request("object/" + BUCKET, key).header("Content-Type", "application/json")
                .method("DELETE", HttpRequest.BodyPublishers.ofString("{\"prefixes\":[\"" + key + "\"]}")).build(), 16384);
        if (!missingObject(response)) requireSuccess(response);
    }

    private boolean missingObject(HttpResponse<byte[]> response) {
        if (response.statusCode() != 400 && response.statusCode() != 404) return false;
        try {
            var body = json.readTree(response.body());
            return "NoSuchKey".equals(body.path("code").asString())
                    || ("404".equals(body.path("statusCode").asString())
                    && "Object not found".equals(body.path("message").asString()));
        } catch (RuntimeException error) { return false; }
    }

    private void requireSuccess(HttpResponse<byte[]> response) throws IOException {
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            // Do not propagate remote bodies, URLs or credentials into logs/errors.
            throw new IOException("Photo storage HTTP " + response.statusCode());
        }
    }

    private HttpResponse<byte[]> send(HttpRequest request, int limit) throws IOException {
        try { return client.send(request, info -> new LimitedBody(limit)); }
        catch (InterruptedException error) {
            Thread.currentThread().interrupt(); throw new IOException("Photo storage request interrupted");
        } catch (IOException error) { throw new IOException("Photo storage request failed"); }
    }

    /** Bound downloads and error bodies while keeping HttpRequest's full-response timeout. */
    private static final class LimitedBody implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private final int limit;
        private Flow.Subscription subscription;
        private long size;
        LimitedBody(int limit) { this.limit = limit; }
        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }
        @Override public void onSubscribe(Flow.Subscription value) { subscription = value; delegate.onSubscribe(value); }
        @Override public void onNext(List<ByteBuffer> buffers) {
            for (var buffer : buffers) size += buffer.remaining();
            if (size > limit) { subscription.cancel(); delegate.onError(new IOException("Photo response exceeds size limit")); }
            else delegate.onNext(buffers);
        }
        @Override public void onError(Throwable error) { delegate.onError(error); }
        @Override public void onComplete() { delegate.onComplete(); }
    }
}
