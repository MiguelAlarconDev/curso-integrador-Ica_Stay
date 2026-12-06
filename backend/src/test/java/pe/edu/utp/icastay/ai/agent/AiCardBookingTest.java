package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.servlet.http.Cookie;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiChatRequest;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.AiChatService;
import pe.edu.utp.icastay.ai.AiCookieCsrfFilter;
import pe.edu.utp.icastay.ai.AiProvider;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.ai.catalog.AiCatalogReader;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.ai.tools.AiToolReader;
import pe.edu.utp.icastay.auth.AuthenticatedUser;
import pe.edu.utp.icastay.hotel.HotelPage;
import pe.edu.utp.icastay.hotel.HotelView;
import pe.edu.utp.icastay.reservation.CreateReservationRequest;
import pe.edu.utp.icastay.reservation.ReservationService;
import pe.edu.utp.icastay.reservation.ReservationView;
import pe.edu.utp.icastay.room.RoomView;
import tools.jackson.databind.json.JsonMapper;

/**
 * 04.4.4 «Reservar» on availability cards: the exact room is verified and quoted again, the usual confirmation card is
 * returned without a model call, and nothing is written until the card is confirmed.
 */
class AiCardBookingTest {
    static final UUID OASIS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final UUID DUNA = UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final UUID GONE = UUID.fromString("44444444-4444-4444-8444-444444444444");
    // 2030-01-01 20:00 in Lima.
    final Clock clock = Clock.fixed(Instant.parse("2030-01-02T01:00:00Z"), ZoneOffset.UTC);
    final RoomView room101 = new RoomView(UUID.randomUUID(), "101", "Familiar", 4, new BigDecimal("150.00"), "PEN");
    final RoomView suite = new RoomView(UUID.randomUUID(), "301", "Suite", 4, new BigDecimal("320.00"), "PEN");
    final RoomView dunaRoom = new RoomView(UUID.randomUUID(), "201", "Doble", 4, new BigDecimal("250.00"), "PEN");
    final AuthenticatedUser guest = new AuthenticatedUser(UUID.randomUUID(), "guest@example.test", "USER");
    AiToolReader reader;
    AiProvider provider;
    ReservationService reservations;
    InMemoryAiReservationActionStore store;
    AiReservationAgent agent;
    AiChatService service;
    AiSessionService sessions;
    AiSessionService.Session session;

    @BeforeEach void setUp() {
        reader = mock(AiToolReader.class);
        var oasis = new HotelView(OASIS, "Oasis", "Hotel", "Av. 1", "Ica");
        var duna = new HotelView(DUNA, "Duna", "Hotel", "Calle 2", "Ica");
        when(reader.search(any(), any(), anyInt(), anyInt())).thenReturn(new HotelPage(List.of(oasis, duna), 0, 5, 2, 1));
        when(reader.hotel(OASIS)).thenReturn(Optional.of(oasis));
        when(reader.hotel(DUNA)).thenReturn(Optional.of(duna));
        when(reader.hotel(GONE)).thenReturn(Optional.empty());
        when(reader.availableRooms(eq(OASIS), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(suite, room101)));
        when(reader.availableRooms(eq(DUNA), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(dunaRoom)));
        when(reader.rooms(eq(OASIS), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(room101, suite)));
        when(reader.rooms(eq(DUNA), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(dunaRoom)));
        provider = mock(AiProvider.class);
        when(provider.supportsTools()).thenReturn(true);
        var history = mock(AiHistoryService.class);
        when(history.findActive(anyString(), anyString(), anyInt(), anyInt())).thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        reservations = mock(ReservationService.class);
        store = spy(new InMemoryAiReservationActionStore());
        agent = new AiReservationAgent(reservations, store, true, clock);
        service = new AiChatService(provider, history, new AiCatalogTool(mock(AiCatalogReader.class)),
                new AiCatalogTools(reader, JsonMapper.builder().build(), clock), new AiConversationContextStore(), new AiTurnResolver(agent));
        sessions = new AiSessionService("", false, "http://localhost:4200");
        session = sessions.create();
    }

    AiChatResponse press(AuthenticatedUser user, UUID hotel, UUID room, String in, String out, int guests) {
        return press(agent, user, hotel, room, in, out, guests);
    }

    AiChatResponse press(AiReservationAgent with, AuthenticatedUser user, UUID hotel, UUID room, String in, String out, int guests) {
        return service.agentStep(session, user, (actor, tools) -> with.prepareFromCard(actor, tools, hotel, room, in, out, guests));
    }

    void noModelAndNoWrites() {
        verify(provider, never()).chat(anyString());
        verify(provider, never()).chat(anyString(), anyList());
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
        verifyNoInteractions(reservations);
    }

    @Test void catalogCardsCarryTheRealRoomIds() {
        service.chat(new AiChatRequest("hoteles en Ica para 2 personas"), session, guest);
        var stay = service.chat(new AiChatRequest("mañana por dos noches"), session, guest);
        var rooms = stay.catalog().hotels().stream().flatMap(hotel -> hotel.rooms().stream()).toList();
        assertFalse(rooms.isEmpty(), stay.answer());
        assertTrue(rooms.stream().allMatch(room -> List.of(room101.id(), suite.id(), dunaRoom.id()).contains(room.id())));
    }

    @Test void pressingReservarPreparesTheCardForExactlyThatRoomWithoutTheModel() {
        // The suite is not the cheapest room: the button never substitutes another room.
        var card = press(guest, OASIS, suite.id(), "2030-01-05", "2030-01-07", 2);
        var action = card.action();
        assertNotNull(action, card.answer());
        assertEquals(AiChatResponse.AGENT_SOURCE, card.source());
        assertEquals("301", action.roomNumber());
        assertEquals("Oasis", action.hotelName());
        assertEquals("2030-01-05", action.checkIn());
        assertEquals("2030-01-07", action.checkOut());
        assertEquals(2, action.guests());
        assertEquals("640.00", action.total());
        assertTrue(card.answer().contains("Confirmar reserva"));
        verify(reader).availableRooms(OASIS, "2030-01-05", "2030-01-07", 2); // Revalidated now.
        noModelAndNoWrites();

        // Same conversation context as the chat: «sí» by text points to the button and still writes nothing.
        assertTrue(service.chat(new AiChatRequest("sí"), session, guest).answer().contains("pulsa el botón"));
        noModelAndNoWrites();

        // Only the explicit confirmation writes, with the persistent key and the quoted total.
        var reservationId = UUID.randomUUID();
        when(reservations.createQuoted(eq(guest.id()), any(), any(), any(), any())).thenReturn(new ReservationView(reservationId,
                guest.id(), suite.id(), java.time.LocalDate.parse("2030-01-05"), java.time.LocalDate.parse("2030-01-07"), 2,
                "PENDING_PAYMENT", Instant.parse("2030-01-02T01:15:00Z"), new BigDecimal("320.00"), new BigDecimal("640.00"), "PEN"));
        var actor = new AiReservationAgent.Actor(guest.id(), "USER", AnonymousOwnerReference.derive(session.secret()), session.conversationId());
        assertEquals(AiAgentData.Outcome.DONE, agent.confirm(action.id(), actor).status());
        verify(reservations).createQuoted(eq(guest.id()), eq(new CreateReservationRequest(suite.id(),
                java.time.LocalDate.parse("2030-01-05"), java.time.LocalDate.parse("2030-01-07"), 2)),
                eq(new BigDecimal("640.00")), eq("PEN"), eq(UUID.fromString(action.id())));
    }

    @Test void aNewPressSupersedesThePreviousCard() {
        var first = press(guest, OASIS, suite.id(), "2030-01-05", "2030-01-07", 2).action();
        var second = press(guest, OASIS, room101.id(), "2030-01-05", "2030-01-07", 2).action();
        assertNotEquals(first.id(), second.id());
        var actor = new AiReservationAgent.Actor(guest.id(), "USER", AnonymousOwnerReference.derive(session.secret()), session.conversationId());
        assertEquals(AiAgentData.Outcome.STALE, agent.confirm(first.id(), actor).status());
        verifyNoInteractions(reservations);
    }

    @Test void staleOrForeignRoomsNeverYieldACard() {
        // Room of another hotel: not in Oasis' available rooms, so no quote and no substitute.
        var foreign = press(guest, OASIS, dunaRoom.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(foreign.action());
        assertTrue(foreign.answer().contains("ya no está disponible"), foreign.answer());
        // Fresh availability of that hotel is shown, with real room ids for a new press.
        var rooms = foreign.catalog().hotels().getFirst().rooms();
        assertEquals(List.of(room101.id(), suite.id()), rooms.stream().map(r -> r.id()).toList());
        assertEquals("/hotels/" + OASIS, foreign.links().getFirst().path());

        // Booked meanwhile: the hotel has no available rooms now.
        when(reader.availableRooms(eq(DUNA), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of()));
        when(reader.rooms(eq(DUNA), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of()));
        var booked = press(guest, DUNA, dunaRoom.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(booked.action());
        assertTrue(booked.answer().contains("ya no está disponible") && !booked.answer().contains("Estas son"), booked.answer());

        // Card from yesterday: the stay is validated again.
        var past = press(guest, OASIS, suite.id(), "2029-12-30", "2030-01-02", 2);
        assertNull(past.action());
        assertTrue(past.answer().contains("vencieron"), past.answer());

        // Hotel no longer active.
        var gone = press(guest, GONE, suite.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(gone.action());
        assertTrue(gone.answer().contains("ya no está disponible en el catálogo"));
        noModelAndNoWrites();
        verify(store, never()).insert(any()); // No confirmation is stored for stale cards.
    }

    @Test void onlyGuestAccountsAndTheFeatureFlagAllowPreparing() {
        var anonymous = press(null, OASIS, suite.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(anonymous.action());
        assertEquals("/login", anonymous.links().getFirst().path());
        var admin = press(new AuthenticatedUser(UUID.randomUUID(), "a@example.test", "HOTEL_ADMIN"), OASIS, suite.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(admin.action());
        assertTrue(admin.answer().contains("solo para cuentas de huésped"));

        var disabled = press(new AiReservationAgent(reservations, store, false, clock), guest, OASIS, suite.id(), "2030-01-05", "2030-01-07", 2);
        assertNull(disabled.action());
        assertTrue(disabled.answer().contains("aún no está habilitada"));
        assertEquals("/hotels/" + OASIS, disabled.links().getFirst().path());
        verifyNoInteractions(reader);
        noModelAndNoWrites();
        verify(store, never()).insert(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]",
            "{\"hotelId\":\"11111111-1111-4111-8111-111111111111\",\"roomId\":\"x\",\"checkIn\":\"2030-01-05\",\"checkOut\":\"2030-01-07\",\"guests\":2}",
            "{\"hotelId\":\"11111111-1111-4111-8111-111111111111\",\"roomId\":\"11111111-1111-4111-8111-111111111111\",\"checkIn\":\"2030-01-05\",\"checkOut\":\"2030-01-07\",\"guests\":\"2\"}",
            "{\"hotelId\":\"11111111-1111-4111-8111-111111111111\",\"roomId\":\"11111111-1111-4111-8111-111111111111\",\"checkIn\":\"05/01/2030\",\"checkOut\":\"2030-01-07\",\"guests\":2}",
            "{\"hotelId\":\"11111111-1111-4111-8111-111111111111\",\"roomId\":\"11111111-1111-4111-8111-111111111111\",\"checkIn\":\"2030-01-05\",\"checkOut\":\"2030-01-07\",\"guests\":9}",
            "{\"hotelId\":\"11111111-1111-4111-8111-111111111111\",\"roomId\":\"11111111-1111-4111-8111-111111111111\",\"checkIn\":\"2030-01-05\",\"checkOut\":\"2030-01-07\",\"guests\":2,\"total\":\"1\"}"})
    void selectionBodiesAreStrict(String body) {
        var mapper = JsonMapper.builder().build();
        var error = assertThrows(Exception.class, () -> mapper.readValue(body, AiRoomSelection.class));
        var cause = error instanceof ResponseStatusException ? error : error.getCause();
        assertInstanceOf(ResponseStatusException.class, cause, error.toString());
    }

    @Test void validSelectionBodyIsRead() {
        var selection = JsonMapper.builder().build().readValue("{\"hotelId\":\"" + OASIS + "\",\"roomId\":\"" + suite.id()
                + "\",\"checkIn\":\"2030-01-05\",\"checkOut\":\"2030-01-07\",\"guests\":2}", AiRoomSelection.class);
        assertEquals(new AiRoomSelection(OASIS, suite.id(), "2030-01-05", "2030-01-07", 2), selection);
    }

    @Test void endpointRequiresUserSessionAndSameOrigin() throws Exception {
        var chat = mock(AiChatService.class);
        var controller = new AiActionController(agent, sessions, chat);
        var selection = new AiRoomSelection(OASIS, suite.id(), "2030-01-05", "2030-01-07", 2);
        var request = new MockHttpServletRequest("POST", "/api/v1/ai/actions/prepare");
        String value = sessions.cookie(session).split(";")[0].split("=", 2)[1];
        request.setCookies(new Cookie(AiSessionService.COOKIE_NAME, value));
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.prepare(selection, null, request)).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> controller.prepare(selection, guest,
                new MockHttpServletRequest("POST", "/api/v1/ai/actions/prepare"))).getStatusCode().value());
        when(chat.agentStep(any(), any(), any())).thenReturn(new AiChatResponse("ok"));
        var response = controller.prepare(selection, guest, request);
        assertEquals(200, response.getStatusCode().value());
        assertEquals("no-store", response.getHeaders().getFirst("Cache-Control"));
        verify(chat).agentStep(argThat(s -> s.conversationId().equals(session.conversationId())), eq(guest), any());

        var filter = new AiCookieCsrfFilter("http://localhost:4200");
        var crossSite = new MockHttpServletRequest("POST", "/api/v1/ai/actions/prepare");
        crossSite.addHeader("Origin", "https://evil.example");
        var rejected = new MockHttpServletResponse();
        filter.doFilter(crossSite, rejected, new MockFilterChain());
        assertEquals(403, rejected.getStatus());
        var noOrigin = new MockHttpServletRequest("POST", "/api/v1/ai/actions/prepare");
        noOrigin.setCookies(new Cookie(AiSessionService.COOKIE_NAME, "x"));
        var second = new MockHttpServletResponse();
        filter.doFilter(noOrigin, second, new MockFilterChain());
        assertEquals(403, second.getStatus());
    }
}
