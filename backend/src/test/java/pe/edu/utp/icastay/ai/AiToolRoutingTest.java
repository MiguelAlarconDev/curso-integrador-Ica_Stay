package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pe.edu.utp.icastay.ai.catalog.AiCatalogReader;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiConversationDocument;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiToolReader;
import tools.jackson.databind.json.JsonMapper;

class AiToolRoutingTest {
    AiProvider provider;
    AiCatalogReader reader;
    AiHistoryService history;
    AiChatService service;
    AiSessionService.Session session;

    @BeforeEach void setUp() {
        provider = mock(AiProvider.class);
        when(provider.supportsTools()).thenReturn(true);
        when(provider.chatWithTools(anyString(), anyList(), any())).thenReturn(new AiChatResponse("ok"));
        reader = mock(AiCatalogReader.class);
        when(reader.readResponse(any())).thenReturn(new AiChatResponse("catálogo", "icastay-public-catalog-v1"));
        history = mock(AiHistoryService.class);
        when(history.findActive(anyString(), anyString(), eq(0), eq(5)))
                .thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        service = new AiChatService(provider, history, new AiCatalogTool(reader),
                new AiCatalogTools(mock(AiToolReader.class), JsonMapper.builder().build()));
        session = new AiSessionService("", false, "http://localhost:4200").create();
    }

    @Test void incompleteCatalogQuestionsGoToToolsInsteadOfFixedHelp() {
        for (String question : List.of("¿Qué hoteles tienen registrados?", "Hoteles en Ica para el próximo fin de semana para 2 personas",
                "Quiero una habitación para 3 personas con presupuesto de 300 soles")) {
            assertEquals("ok", service.chat(new AiChatRequest(question), session).answer(), question);
        }
        verify(provider, times(3)).chatWithTools(anyString(), anyList(), notNull());
        verify(provider, never()).chat(anyString());
        verifyNoInteractions(reader);
    }

    @Test void refusalsStayDeterministicAndCompleteSearchesKeepCriteriaThroughTools() {
        assertTrue(service.chat(new AiChatRequest("Reserva el hotel Oasis en Ica"), session).answer().startsWith("Solo consulto"));
        assertTrue(service.chat(new AiChatRequest("Hotel con piscina en Ica"), session).answer().startsWith("No dispongo de políticas"));
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
        assertEquals("ok", service.chat(new AiChatRequest("Busca un hotel en Ica para dos personas"), session).answer());
        verify(provider).chatWithTools(anyString(), anyList(), notNull());
        verifyNoInteractions(reader);
    }

    @Test void toolAnswersAreNotReplayedAsCurrentPrices() {
        var old = new AiConversationDocument(java.util.UUID.randomUUID().toString(), 1, session.conversationId(), "0".repeat(64),
                "Precios del Oasis", "150 PEN", AiCatalogTools.SOURCE, java.time.Instant.now(), java.time.Instant.now().plusSeconds(60));
        when(history.findActive(anyString(), anyString(), eq(0), eq(5)))
                .thenReturn(new AiHistoryService.HistoryPage(true, List.of(old), 0, 5, false));
        service.chat(new AiChatRequest("¿Y para 3 personas?"), session);
        verify(provider).chatWithTools(eq("¿Y para 3 personas?"), argThat(turns -> turns.size() == 1
                && turns.getFirst().question().equals("Precios del Oasis") && !turns.getFirst().answer().contains("150")), any());
    }

    @Test void providersWithoutToolsKeepPreviousCatalogBehaviour() {
        when(provider.supportsTools()).thenReturn(false);
        when(provider.chat(anyString())).thenReturn("texto");
        assertTrue(service.chat(new AiChatRequest("¿Qué hoteles tienen registrados?"), session).answer().startsWith("Indica la ciudad"));
        assertEquals("texto", service.chat(new AiChatRequest("Crea un itinerario en Ica"), session).answer());
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
    }
}
