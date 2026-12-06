package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import pe.edu.utp.icastay.ai.AiChatRequest;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.AiChatService;
import pe.edu.utp.icastay.ai.AiProvider;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.ai.catalog.AiCatalogReader;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.ai.tools.AiToolReader;
import pe.edu.utp.icastay.hotel.HotelPage;
import pe.edu.utp.icastay.hotel.HotelView;
import pe.edu.utp.icastay.room.RoomView;
import tools.jackson.databind.json.JsonMapper;

/** Final QA of AI 2.0: natural-language guests, availability before limiting, full stay price, no model calls. */
class AiFinalQaTest {
    static final UUID FULL = UUID.fromString("44444444-4444-4444-8444-444444444444");
    static final UUID PRICEY = UUID.fromString("55555555-5555-4555-8555-555555555555");
    static final UUID OASIS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final UUID DUNA = UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final UUID SOL = UUID.fromString("66666666-6666-4666-8666-666666666666");
    // 2030-01-02 01:00 UTC = 2030-01-01 20:00 in Lima: «mañana» is 2030-01-02.
    static final Clock CLOCK = Clock.fixed(Instant.parse("2030-01-02T01:00:00Z"), ZoneOffset.UTC);

    AiToolReader reader;
    AiProvider provider;
    AiChatService service;
    AiSessionService.Session session;

    static HotelView hotel(UUID id, String name) { return new HotelView(id, name, "Hotel", "Calle 1", "Ica"); }
    static RoomView room(String number, String price) { return new RoomView(UUID.randomUUID(), number, "Doble", 4, new BigDecimal(price), "PEN"); }

    @BeforeEach void setUp() {
        reader = mock(AiToolReader.class);
        // Catalog order puts a full hotel and an over-budget hotel first: they must not hide the available ones.
        var hotels = List.of(hotel(FULL, "Lleno"), hotel(PRICEY, "Caro"), hotel(OASIS, "Oasis"), hotel(DUNA, "Duna"), hotel(SOL, "Sol"));
        when(reader.search(any(), any(), anyInt(), anyInt())).thenReturn(new HotelPage(hotels, 0, 10, 5, 1));
        var rooms = java.util.Map.of(FULL, List.<RoomView>of(), PRICEY, List.of(room("901", "900.00")),
                OASIS, List.of(room("101", "150.00")), DUNA, List.of(room("201", "250.00")), SOL, List.of(room("301", "420.00")));
        rooms.forEach((id, list) -> {
            when(reader.hotel(id)).thenReturn(hotels.stream().filter(h -> h.id().equals(id)).findFirst());
            when(reader.rooms(eq(id), anyString(), anyString(), anyInt())).thenReturn(Optional.of(list));
            when(reader.availableRooms(eq(id), anyString(), anyString(), anyInt())).thenReturn(Optional.of(list));
        });
        provider = mock(AiProvider.class);
        when(provider.supportsTools()).thenReturn(true);
        when(provider.model()).thenReturn("m");
        var history = mock(AiHistoryService.class);
        when(history.findActive(anyString(), anyString(), anyInt(), anyInt())).thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        service = new AiChatService(provider, history, new AiCatalogTool(mock(AiCatalogReader.class)),
                new AiCatalogTools(reader, JsonMapper.builder().build(), CLOCK), new AiConversationContextStore(), new AiTurnResolver((AiReservationAgent) null));
        session = new AiSessionService("", false, "http://localhost:4200").create();
    }

    AiChatResponse say(String message) { return service.chat(new AiChatRequest(message), session, null); }

    @Test void regressionConversationWithoutTheModel() {
        var first = say("Busco una habitación en Ica para una persona");
        assertEquals(AiCatalogTools.SOURCE, first.source(), first.answer());
        assertTrue(first.answer().contains("1 huésped por habitación"), first.answer());
        assertTrue(first.answer().contains("fechas de entrada y salida"), first.answer());
        assertFalse(first.answer().contains("número de huéspedes"), "Guests already given: never asked again");

        var stay = say("mañana por dos noches");
        verify(reader).search(null, "Ica", 0, 10);
        verify(reader).rooms(OASIS, "2030-01-02", "2030-01-04", 1);
        assertEquals("2030-01-02", stay.catalog().checkIn());
        assertEquals(1, stay.catalog().guests());
        assertEquals(List.of("Caro", "Oasis", "Duna"), stay.catalog().hotels().stream().map(h -> h.name()).toList(),
                "Available hotels first; the full one is not among the three shown");

        var budget = say("presupuesto 500");
        assertEquals(List.of("Oasis", "Duna", "Sol"), budget.catalog().hotels().stream().map(h -> h.name()).toList(),
                "Within budget first: the over-budget hotel no longer takes a slot");
        assertFalse(budget.answer().contains("900"), budget.answer());

        var price = say("precio total");
        assertEquals(AiCatalogTools.SOURCE, price.source());
        String answer = price.answer();
        assertTrue(answer.contains("**Precio de la estancia en Oasis** (habitación 101, 2030-01-02 → 2030-01-04)"), answer);
        assertTrue(answer.contains("- Precio por noche: 150.00 PEN\n- Noches: 2\n- Total: 150.00 × 2 noches = **300.00 PEN**"), answer);
        assertTrue(answer.contains("250.00 × 2 noches = **500.00 PEN**") && answer.contains("420.00 × 2 noches = **840.00 PEN**"), answer);
        assertFalse(answer.contains("¿Para qué hotel?"), "Price is shown instead of asking for the hotel first");
        assertTrue(answer.contains("Responde con el número o el nombre del hotel"), answer);

        var choice = say("1"); // The quoted options stay selectable without repeating the question.
        assertTrue(choice.answer().contains("**Precio de la estancia en Oasis**"), choice.answer());
        assertFalse(choice.answer().contains("Duna"), choice.answer());

        verify(provider, never()).chat(anyString());
        verify(provider, never()).chat(anyString(), anyList());
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
    }

    @Test void noAvailabilityIsExplainedWhenThePriceIsRequested() {
        for (var id : List.of(FULL, PRICEY, OASIS, DUNA, SOL)) {
            when(reader.rooms(eq(id), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of()));
            when(reader.availableRooms(eq(id), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of()));
        }
        say("hoteles en Ica para dos personas");
        say("mañana por dos noches");
        var price = say("precio total");
        assertTrue(price.answer().contains("No hay habitaciones disponibles para esas fechas y 2 huéspedes, así que no puedo calcular un precio total."),
                price.answer());
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "una persona;1", "dos personas;2", "somos tres;3", "cuatro huéspedes;4", "para mí;1", "solo yo;1",
            "viajo sola;1", "seremos dos;2", "para 2 adultos;2"})
    void guestsInNaturalLanguageKeepContext(String message, int guests) {
        say("hoteles en Ica");
        var answer = say(message).answer();
        assertTrue(answer.startsWith("Anoté " + guests + (guests == 1 ? " huésped." : " huéspedes.")), answer);
        assertFalse(answer.contains("número de huéspedes"), answer);
        assertTrue(answer.contains("fechas de entrada y salida"), answer);
        verify(provider, never()).chat(anyString(), anyList());
    }

    @Test void guestLimitStillApplies() {
        say("hoteles en Ica");
        assertTrue(say("somos cinco").answer().startsWith("Cada reserva admite de 1 a 4 huéspedes"));
    }

    @Test void companionsAreNotMistakenForOneGuest() {
        say("hoteles en Ica");
        when(provider.chatWithTools(anyString(), anyList(), any())).thenReturn(new AiChatResponse("¿Cuántos serán?", "m"));
        var answer = say("para mi pareja y yo").answer(); // Not simple: goes to the model, never recorded as one guest.
        assertFalse(answer.startsWith("Anoté 1"), answer);
        verify(provider).chatWithTools(anyString(), anyList(), any());
    }
}
