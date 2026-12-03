package pe.edu.utp.icastay.ai;

import java.net.URI;
import java.net.http.*;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.*;

public class GroqClient extends AbstractAiClient {
    private final String apiKey;
    private final String model;
    private final URI endpoint;

    public GroqClient(HttpClient client, ObjectMapper mapper, AiProperties properties, String apiKey, String model) {
        this(client, mapper, properties, apiKey, model,
                URI.create("https://api.groq.com/openai/v1/chat/completions"));
    }

    // Package-private endpoint override for local HTTP contract tests only.
    GroqClient(HttpClient client, ObjectMapper mapper, AiProperties properties, String apiKey, String model, URI endpoint) {
        super(client, mapper, properties);
        if (apiKey == null || !apiKey.matches("[!-~]+") || model == null || model.isBlank()
                || model.length() > 128 || model.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Configuración de Groq inválida");
        }
        this.apiKey = apiKey;
        this.model = model;
        this.endpoint = endpoint;
    }

    public String model() { return model; }

    protected HttpRequest request(String message, List<OllamaContextTurn> turns) {
        if (!AiHistoryPrivacy.mayStore(message, "")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No incluyas datos personales, credenciales ni información privada en la consulta");
        }
        var safeTurns = turns.stream().filter(turn -> AiHistoryPrivacy.mayStore(turn.question(), turn.answer())).toList();
        var payload = Map.of("model", model, "messages", contextMessages(message, safeTurns),
                "stream", false, "max_completion_tokens", properties.maxTokens());
        return HttpRequest.newBuilder(endpoint).timeout(properties.responseTimeout())
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload))).build();
    }

    protected JsonNode content(JsonNode body) {
        return body.path("choices").path(0).path("message").path("content");
    }
}
