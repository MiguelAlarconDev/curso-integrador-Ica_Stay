package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import pe.edu.utp.icastay.ai.history.AiHistoryService;

@ExtendWith(OutputCaptureExtension.class)
class AiHistoryOutcomeTest {
    @Test void skipsWithSanitizedReasonsAndNoPersistence(CapturedOutput output) {
        var history = mock(AiHistoryService.class);
        var service = new AiChatService(mock(AiProvider.class), history,
                mock(pe.edu.utp.icastay.ai.catalog.AiCatalogTool.class));
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        service.completed(new AiChatRequest("password=private-marker"), new AiChatResponse("Respuesta"), session);
        Thread.currentThread().interrupt();
        try { service.completed(new AiChatRequest("Pregunta"), new AiChatResponse("Respuesta"), session); }
        finally { Thread.interrupted(); }
        verifyNoInteractions(history);
        assertTrue(output.getOut().contains("result=SKIPPED_PRIVACY"));
        assertTrue(output.getOut().contains("result=SKIPPED_INTERRUPTED"));
        assertFalse(output.getAll().contains("private-marker"));
        assertFalse(output.getAll().contains(session.secret()));
        assertFalse(output.getAll().contains(session.conversationId()));
    }
}
