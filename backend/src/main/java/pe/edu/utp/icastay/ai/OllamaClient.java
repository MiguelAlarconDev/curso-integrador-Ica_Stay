package pe.edu.utp.icastay.ai;

import java.net.http.*;
import java.util.List;
import tools.jackson.databind.*;

public class OllamaClient extends AbstractAiClient {
    public OllamaClient(HttpClient client, ObjectMapper mapper, AiProperties properties) {
        super(client, mapper, properties);
    }
    public String model() { return properties.model(); }
    protected HttpRequest request(String message, List<OllamaContextTurn> turns) {
        var payload = new OllamaChatRequest(model(), contextMessages(message, turns), false,
                new OllamaChatRequest.Options(properties.maxTokens()));
        return HttpRequest.newBuilder(properties.baseUrl().resolve("/api/chat"))
                .timeout(properties.responseTimeout()).header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
    }
    protected JsonNode content(JsonNode body) { return body.path("message").path("content"); }
}
