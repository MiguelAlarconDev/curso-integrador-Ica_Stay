package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import pe.edu.utp.icastay.ai.catalog.*;
import pe.edu.utp.icastay.ai.history.*;

class AiTourismConversationTest {
    @ParameterizedTest
    @ValueSource(strings = {"Crea un itinerario de dos días en Ica", "¿Qué desayuno típico puedo probar?",
            "Precio del transporte en Ica", "Somos 3 personas y preferimos museos",
            "¿Qué platos puedo comer en Arequipa?", "¿Cómo llegar a Huacachina?",
            "Cuéntame la cultura de Nazca", "Mi presupuesto es 400 PEN", "¿Y el segundo día?",
            "Precios de tours en Paracas"})
    void openQuestionsReachProviderWithoutQueryingCatalog(String question) {
        var reader = mock(AiCatalogReader.class);
        var catalog = new AiCatalogTool(reader);
        var provider = mock(AiProvider.class);
        var history = mock(AiHistoryService.class);
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        when(history.findActive(session.conversationId(), session.secret(), 0, 5))
                .thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        when(provider.chat(question)).thenReturn("Orientación general sin verificación en tiempo real.");
        try {
            var answer = new AiChatService(provider, history, catalog).chat(new AiChatRequest(question), session);
            assertEquals("Orientación general sin verificación en tiempo real.", answer.answer());
            verify(provider).chat(question);
            verifyNoInteractions(reader);
        } finally { catalog.close(); }
    }

    @Test void preservesDatesGuestsBudgetPreferencesAndLatestCorrectionWithoutOldCatalogFacts() {
        var session = new AiSessionService("", false, "http://localhost:4200").create();
        var history = mock(AiHistoryService.class);
        var provider = mock(AiProvider.class);
        var now = Instant.now();
        var old = new AiConversationDocument(UUID.randomUUID().toString(), 1, session.conversationId(), "0".repeat(64),
                "Habitaciones en Ica del 2030-01-02 al 2030-01-04 para 2 huéspedes; presupuesto 400 PEN, prefiero tranquilidad",
                "Hotel anterior 100 PEN disponible", "icastay-public-catalog-v1", now, now.plusSeconds(60));
        var correction = new AiConversationDocument(UUID.randomUUID().toString(), 1, session.conversationId(), "0".repeat(64),
                "Ahora somos 3 personas y preferimos museos", "Entendido", "model", now, now.plusSeconds(60));
        when(history.findActive(session.conversationId(), session.secret(), 0, 5))
                .thenReturn(new AiHistoryService.HistoryPage(true, List.of(correction, old), 0, 5, false));
        when(provider.chat(eq("¿Y el segundo día?"), anyList())).thenAnswer(call -> {
            List<OllamaContextTurn> turns = call.getArgument(1);
            var messages = AbstractAiClient.contextMessages(call.getArgument(0), turns);
            assertTrue(messages.get(1).content().contains("2030-01-02"));
            assertTrue(messages.get(1).content().contains("2 huéspedes; presupuesto 400 PEN"));
            assertTrue(messages.get(3).content().contains("3 personas"));
            assertTrue(messages.get(3).content().contains("museos"));
            assertTrue(messages.stream().noneMatch(m -> m.content().contains("100 PEN disponible")));
            assertEquals("¿Y el segundo día?", messages.getLast().content());
            return "Itinerario orientativo";
        });
        var service = new AiChatService(provider, history, mock(AiCatalogTool.class));
        assertEquals("Itinerario orientativo", service.chat(new AiChatRequest("¿Y el segundo día?"), session).answer());
        verify(history).findActive(session.conversationId(), session.secret(), 0, 5);
    }
}
