package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Final QA: brief tourism answers without tables by default and without provider citation markers. */
class AiAnswerStyleTest {
    @Test void citationMarkersAreRemoved() {
        assertEquals("La Huacachina es un oasis cercano a Ica. Fuente: [PromPerú](https://www.peru.travel/es).",
                AbstractAiClient.stripCitationMarkers("La Huacachina es un oasis cercano a Ica 【1†fuente】. Fuente: [PromPerú](https://www.peru.travel/es)【2】."));
        assertEquals("Sin marcas.", AbstractAiClient.stripCitationMarkers("Sin marcas."));
    }

    @Test void promptAsksForBriefAnswersWithoutTablesOrUnsupportedClaims() {
        String prompt = AbstractAiClient.SYSTEM_PROMPT;
        assertTrue(prompt.contains("máximo de 150 palabras"));
        assertTrue(prompt.contains("no uses tablas salvo que las pidan"));
        assertTrue(prompt.contains("no uses marcas de cita"));
        assertTrue(prompt.contains("solo si la evidencia documental los respalda"));
    }
}
