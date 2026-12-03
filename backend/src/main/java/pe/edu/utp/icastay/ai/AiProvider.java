package pe.edu.utp.icastay.ai;

import java.util.List;

public interface AiProvider {
    String chat(String message);
    String chat(String message, List<OllamaContextTurn> newestFirst);
    String model();
}
