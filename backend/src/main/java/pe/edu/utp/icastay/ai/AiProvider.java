package pe.edu.utp.icastay.ai;

import java.util.List;

public interface AiProvider {
    String chat(String message);
    String chat(String message, List<OllamaContextTurn> newestFirst);
    String model();

    /** Native read-only tool calling; providers without it keep the deterministic catalog path. */
    default boolean supportsTools() { return false; }

    default AiChatResponse chatWithTools(String message, List<OllamaContextTurn> newestFirst,
            pe.edu.utp.icastay.ai.tools.AiToolSession tools) {
        return new AiChatResponse(chat(message, newestFirst));
    }
}
