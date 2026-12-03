package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class AiChatServiceTest {
    @Test
    void nullRequestAndNullMessageAreRejectedBeforeClient() {
        var client = mock(OllamaClient.class);
        var service = new AiChatService(client, mock(pe.edu.utp.icastay.ai.history.AiHistoryService.class),
                mock(pe.edu.utp.icastay.ai.catalog.AiCatalogTool.class));
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.chat(null, null)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.chat(new AiChatRequest(null), null)).getStatusCode().value());
        verifyNoInteractions(client);
    }
    @Test
    void persistsSelectedProviderModelInsteadOfOllamaConfiguration() {
        var provider = mock(AiProvider.class);
        when(provider.model()).thenReturn("groq-selected-model");
        var history = mock(pe.edu.utp.icastay.ai.history.AiHistoryService.class);
        var service = new AiChatService(provider, history,
                mock(pe.edu.utp.icastay.ai.catalog.AiCatalogTool.class));
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        service.completed(new AiChatRequest("Orientación en Ica"), new AiChatResponse("Consulta el catálogo"), session);
        verify(history).storeCompleted(session.conversationId(), session.secret(), "Orientación en Ica",
                "Consulta el catálogo", "groq-selected-model");
    }
}
