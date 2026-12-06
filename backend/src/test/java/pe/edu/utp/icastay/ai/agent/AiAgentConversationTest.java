package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiChatRequest;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.AiChatService;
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
import pe.edu.utp.icastay.reservation.UserReservationPage;
import pe.edu.utp.icastay.reservation.UserReservationView;
import pe.edu.utp.icastay.room.RoomView;
import tools.jackson.databind.json.JsonMapper;

/**
 * 04.3 QA conversation and reservation agent, end to end at service level (real resolver, tools, agent and stores;
 * mocked data services and provider). The provider must never be called for these turns.
 */
class AiAgentConversationTest {
    static final UUID OASIS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    static final UUID DUNA = UUID.fromString("22222222-2222-4222-8222-222222222222");
    static final UUID ROOM_101 = UUID.fromString("33333333-3333-4333-8333-333333333333");
    // 2030-01-02 01:00 UTC = 2030-01-01 20:00 in Lima: «mañana» is 2030-01-02.
    static final Instant START = Instant.parse("2030-01-02T01:00:00Z");

    final AtomicReference<Instant> now = new AtomicReference<>(START);
    final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return Clock.fixed(now.get(), zone); }
        @Override public Instant instant() { return now.get(); }
    };
    AiToolReader reader;
    AiProvider provider;
    ReservationService reservations;
    InMemoryAiReservationActionStore store;
    AiReservationAgent agent;
    AiConversationContextStore contexts;
    AiChatService service;
    AiSessionService sessions;
    AiSessionService.Session session;
    AuthenticatedUser guest = new AuthenticatedUser(UUID.randomUUID(), "guest@example.test", "USER");

    @BeforeEach void setUp() {
        reader = mock(AiToolReader.class);
        var oasis = new HotelView(OASIS, "Oasis", "Hotel familiar", "Av. Angostura 1", "Ica");
        var duna = new HotelView(DUNA, "Duna", "Hotel", "Calle 2", "Ica");
        var room101 = new RoomView(ROOM_101, "101", "Familiar", 4, new BigDecimal("150.00"), "PEN");
        var suite = new RoomView(UUID.randomUUID(), "301", "Suite", 4, new BigDecimal("320.00"), "PEN");
        var dunaRoom = new RoomView(UUID.randomUUID(), "201", "Doble", 4, new BigDecimal("250.00"), "PEN");
        when(reader.search(any(), any(), anyInt(), anyInt())).thenReturn(new HotelPage(List.of(oasis, duna), 0, 5, 2, 1));
        when(reader.hotel(OASIS)).thenReturn(Optional.of(oasis));
        when(reader.hotel(DUNA)).thenReturn(Optional.of(duna));
        when(reader.availableRooms(eq(OASIS), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(suite, room101)));
        when(reader.availableRooms(eq(DUNA), anyString(), anyString(), anyInt())).thenReturn(Optional.of(List.of(dunaRoom)));
        provider = mock(AiProvider.class);
        when(provider.supportsTools()).thenReturn(true);
        when(provider.model()).thenReturn("m");
        when(provider.chat(anyString())).thenReturn("respuesta del modelo");
        var history = mock(AiHistoryService.class);
        when(history.findActive(anyString(), anyString(), anyInt(), anyInt())).thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 5, false));
        reservations = mock(ReservationService.class);
        store = new InMemoryAiReservationActionStore();
        agent = new AiReservationAgent(reservations, store, true, clock);
        contexts = new AiConversationContextStore();
        service = new AiChatService(provider, history, new AiCatalogTool(mock(AiCatalogReader.class)),
                new AiCatalogTools(reader, JsonMapper.builder().build(), clock), contexts, new AiTurnResolver(agent));
        sessions = new AiSessionService("", false, "http://localhost:4200");
        session = sessions.create();
    }

    AiChatResponse say(String message) { return service.chat(new AiChatRequest(message), session, null); }
    AiChatResponse say(String message, AuthenticatedUser user) { return service.chat(new AiChatRequest(message), session, user); }
    AiReservationAgent.Actor actor(AuthenticatedUser user, AiSessionService.Session from) {
        return new AiReservationAgent.Actor(user.id(), user.role(), AnonymousOwnerReference.derive(from.secret()), from.conversationId());
    }

    @Test void qaConversationIsResolvedWithoutTheModel() {
        var hotels = say("hoteles");
        assertTrue(hotels.answer().contains("**Oasis** (Ica)") && hotels.answer().contains("**Duna** (Ica)"), hotels.answer());

        var budget = say("presupuesto 200");
        assertTrue(budget.answer().contains("presupuesto hasta 200 por noche"), budget.answer());
        assertTrue(budget.answer().contains("fechas de entrada y salida") && budget.answer().contains("número de huéspedes"));

        var guests = say("4");
        assertTrue(guests.answer().startsWith("Anoté 4 huéspedes."), guests.answer());
        assertFalse(guests.answer().contains("número de huéspedes"), "Never asks again for data already given");
        assertTrue(guests.answer().contains("fechas de entrada y salida"));

        var stay = say("mañana por dos noches");
        verify(reader).availableRooms(OASIS, "2030-01-02", "2030-01-04", 4);
        assertEquals("2030-01-02", stay.catalog().checkIn());
        assertTrue(stay.answer().contains("Habitación 101"), stay.answer());
        assertFalse(stay.answer().contains("320"), "Budget filter applied");

        var price = say("precio total");
        assertTrue(price.answer().contains("150.00 × 2 noches = **300.00 PEN**"), price.answer());
        assertEquals(AiCatalogTools.SOURCE, price.source());

        verify(provider, never()).chat(anyString());
        verify(provider, never()).chat(anyString(), anyList());
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
    }

    @Test void contextIsIsolatedPerSessionAndBareNumbersNeedAQuestion() {
        say("hoteles");
        say("presupuesto 200");
        var other = sessions.create();
        var answer = service.chat(new AiChatRequest("4"), other, null);
        assertEquals("respuesta del modelo", answer.answer(), "Without a pending question «4» goes to the model");
        verify(provider).chat("4");
        assertNull(contexts.find(AnonymousOwnerReference.derive(other.secret()), other.conversationId()).budgetPerNight());
        assertEquals(0, new BigDecimal("200").compareTo(contexts.find(AnonymousOwnerReference.derive(session.secret()), session.conversationId()).budgetPerNight()));
        // Same conversation id with another owner secret (forged cookie) sees nothing.
        var forged = new AiSessionService.Session(other.secret(), session.conversationId(), session.expiresAt());
        assertNull(contexts.find(AnonymousOwnerReference.derive(forged.secret()), forged.conversationId()).budgetPerNight());
    }

    @Test void tourismQuestionsUseThePlainPathWithoutTools() {
        say("¿Qué puedo visitar en Huacachina?");
        verify(provider).chat("¿Qué puedo visitar en Huacachina?");
        verify(provider, never()).chatWithTools(anyString(), anyList(), any());
    }

    private AiChatResponse prepareBooking() {
        say("hoteles en Ica para 4 personas", guest);
        say("mañana por dos noches", guest);
        var question = say("quiero reservar", guest);
        assertTrue(question.answer().contains("¿Para qué hotel?") && question.answer().contains("2. Duna"), question.answer());
        return say("1", guest);
    }

    @Test void reservationsRequireAGuestAccount() {
        var anonymous = say("mis reservas");
        assertTrue(anonymous.answer().contains("inicia sesión"));
        assertEquals("/login", anonymous.links().getFirst().path());
        var admin = say("quiero reservar", new AuthenticatedUser(UUID.randomUUID(), "a@example.test", "HOTEL_ADMIN"));
        assertTrue(admin.answer().contains("solo para cuentas de huésped"));
        verifyNoInteractions(reservations);
        assertThrows(ResponseStatusException.class, () -> agent.confirm(UUID.randomUUID().toString(),
                new AiReservationAgent.Actor(null, null, AnonymousOwnerReference.derive(session.secret()), session.conversationId())));
    }

    @Test void bookingCardConfirmationIsBoundIdempotentAndRevalidated() {
        var card = prepareBooking();
        var action = card.action();
        assertNotNull(action, card.answer());
        assertEquals(AiReservationAction.Type.CREATE, action.type());
        assertEquals("Oasis", action.hotelName());
        assertEquals("101", action.roomNumber());
        assertEquals("2030-01-02", action.checkIn());
        assertEquals("2030-01-04", action.checkOut());
        assertEquals(4, action.guests());
        assertEquals("300.00", action.total());
        assertEquals(AiChatResponse.AGENT_SOURCE, card.source());
        verifyNoInteractions(reservations); // Preparing never writes.

        // «sí» by text never writes: it points to the button.
        assertTrue(say("sí", guest).answer().contains("pulsa el botón"));
        verifyNoInteractions(reservations);

        // Other user, other browser session or other conversation: the token matches nothing.
        var stranger = new AuthenticatedUser(UUID.randomUUID(), "x@example.test", "USER");
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> agent.confirm(action.id(), actor(stranger, session))).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> agent.confirm(action.id(), actor(guest, sessions.create()))).getStatusCode().value());

        var reservationId = UUID.randomUUID();
        when(reservations.listOwn(eq(guest.id()), eq(0))).thenReturn(new UserReservationPage(List.of(), 0, 20, 0, 0));
        when(reservations.createQuoted(eq(guest.id()), any(), any(), any(), any())).thenReturn(new ReservationView(reservationId, guest.id(),
                ROOM_101, LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 4, "PENDING_PAYMENT", START.plusSeconds(900),
                new BigDecimal("150.00"), new BigDecimal("300.00"), "PEN"));
        when(reservations.findOwn(guest.id(), reservationId)).thenReturn(view(reservationId, "PENDING_PAYMENT"));
        var done = agent.confirm(action.id(), actor(guest, session));
        assertEquals(AiAgentData.Outcome.DONE, done.status());
        assertEquals(reservationId.toString(), done.reservationId());
        assertEquals("/my-reservations/" + reservationId, done.links().getFirst().path());
        verify(reservations).createQuoted(guest.id(), new CreateReservationRequest(ROOM_101, LocalDate.of(2030, 1, 2),
                LocalDate.of(2030, 1, 4), 4), new BigDecimal("300.00"), "PEN", UUID.fromString(action.id()));

        // Idempotent: the same confirmation returns the same reservation and never books twice.
        var again = agent.confirm(action.id(), actor(guest, session));
        assertEquals(AiAgentData.Outcome.DONE, again.status());
        assertEquals(reservationId.toString(), again.reservationId());
        verify(reservations, times(1)).createQuoted(any(), any(), any(), any(), any());
    }

    @Test void concurrentConfirmationsBookOnce() throws Exception {
        var action = prepareBooking().action();
        when(reservations.listOwn(eq(guest.id()), eq(0))).thenReturn(new UserReservationPage(List.of(), 0, 20, 0, 0));
        var reservationId = UUID.randomUUID();
        var calls = new AtomicInteger();
        var release = new CountDownLatch(1);
        when(reservations.createQuoted(any(), any(), any(), any(), any())).thenAnswer(invocation -> {
            calls.incrementAndGet();
            release.await(5, TimeUnit.SECONDS);
            return new ReservationView(reservationId, guest.id(), ROOM_101, LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 4,
                    "PENDING_PAYMENT", START.plusSeconds(900), new BigDecimal("150.00"), new BigDecimal("300.00"), "PEN");
        });
        when(reservations.findOwn(guest.id(), reservationId)).thenReturn(view(reservationId, "PENDING_PAYMENT"));
        var pool = Executors.newFixedThreadPool(8);
        var results = new ArrayList<java.util.concurrent.Future<AiAgentData.ConfirmResult>>();
        for (int i = 0; i < 8; i++) results.add(pool.submit(() -> agent.confirm(action.id(), actor(guest, session))));
        Thread.sleep(200);
        release.countDown();
        var outcomes = new ArrayList<AiAgentData.Outcome>();
        for (var result : results) outcomes.add(result.get(5, TimeUnit.SECONDS).status());
        pool.shutdown();
        assertEquals(1, calls.get(), "Exactly one request executes the write");
        assertEquals(1, outcomes.stream().filter(AiAgentData.Outcome.DONE::equals).count(), outcomes.toString());
        assertTrue(outcomes.stream().allMatch(o -> o == AiAgentData.Outcome.DONE || o == AiAgentData.Outcome.IN_PROGRESS), outcomes.toString());
    }

    @Test void changedPriceOrAvailabilityRequiresANewConfirmation() {
        var first = prepareBooking().action();
        when(reservations.listOwn(eq(guest.id()), eq(0))).thenReturn(new UserReservationPage(List.of(), 0, 20, 0, 0));
        when(reservations.createQuoted(any(), any(), any(), any(), any())).thenThrow(new ReservationService.QuoteChangedException());
        var changed = agent.confirm(first.id(), actor(guest, session));
        assertEquals(AiAgentData.Outcome.PRICE_CHANGED, changed.status());
        assertEquals(AiAgentData.Outcome.STALE, agent.confirm(first.id(), actor(guest, session)).status(), "Never retried silently");

        var second = say("quiero reservar", guest).action(); // hotel already selected: card directly
        assertNotEquals(first.id(), second.id());
        reset(reservations);
        when(reservations.listOwn(eq(guest.id()), eq(0))).thenReturn(new UserReservationPage(List.of(), 0, 20, 0, 0));
        when(reservations.createQuoted(any(), any(), any(), any(), any())).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT));
        assertEquals(AiAgentData.Outcome.UNAVAILABLE, agent.confirm(second.id(), actor(guest, session)).status());
    }

    @Test void expiredSupersededAndTransientFailures() {
        var first = prepareBooking().action();
        var second = say("quiero reservar", guest).action(); // hotel already selected: card directly
        assertEquals(AiAgentData.Outcome.STALE, agent.confirm(first.id(), actor(guest, session)).status(), "Only the newest card is valid");

        when(reservations.createQuoted(any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));
        var retry = agent.confirm(second.id(), actor(guest, session));
        assertEquals(AiAgentData.Outcome.RETRY, retry.status());
        now.set(START.plus(AiReservationAgent.CONFIRMATION_TTL).plusSeconds(1));
        assertEquals(AiAgentData.Outcome.EXPIRED, agent.confirm(second.id(), actor(guest, session)).status());
        verify(reservations, times(1)).createQuoted(any(), any(), any(), any(), any());
    }

    @Test void cancellationOfAnUnpaidReservation() {
        var reservationId = UUID.randomUUID();
        var paid = view(UUID.randomUUID(), "CONFIRMED");
        when(reservations.listOwn(guest.id(), 0)).thenReturn(new UserReservationPage(List.of(view(reservationId, "PENDING_PAYMENT"), paid), 0, 20, 2, 1));
        var list = say("mis reservas", guest);
        assertEquals(2, list.reservations().size());
        verify(provider, never()).chat(anyString());

        var card = say("cancelar mi reserva", guest);
        assertEquals(AiReservationAction.Type.CANCEL, card.action().type());
        assertEquals(reservationId.toString(), card.action().reservationId());
        when(reservations.findOwn(guest.id(), reservationId)).thenReturn(view(reservationId, "PENDING_PAYMENT"));
        when(reservations.cancelOwnPending(guest.id(), reservationId, UUID.fromString(card.action().id()))).thenReturn(view(reservationId, "CANCELLED"));
        var done = agent.confirm(card.action().id(), actor(guest, session));
        assertEquals(AiAgentData.Outcome.DONE, done.status());
        verify(reservations).cancelOwnPending(guest.id(), reservationId, UUID.fromString(card.action().id()));

        when(reservations.listOwn(guest.id(), 0)).thenReturn(new UserReservationPage(List.of(paid), 0, 20, 1, 1));
        assertTrue(say("cancelar mi reserva", guest).answer().contains("pagadas no se cancelan"));
    }

    @Test void writesAreOffByDefault() {
        var disabled = new AiReservationAgent(reservations, store, false, clock);
        service = new AiChatService(provider, mock(AiHistoryService.class), new AiCatalogTool(mock(AiCatalogReader.class)),
                new AiCatalogTools(reader, JsonMapper.builder().build(), clock), contexts, new AiTurnResolver(disabled));
        say("hoteles en Ica para 4 personas", guest);
        say("mañana por dos noches", guest);
        var answer = say("quiero reservar", guest);
        assertNull(answer.action());
        assertTrue(answer.answer().contains("aún no está habilitada"));
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> disabled.confirm(UUID.randomUUID().toString(),
                actor(guest, session))).getStatusCode().value());
        verifyNoInteractions(reservations);
    }

    @Test void agentAnswersAreRedactedInHistory() {
        var history = mock(AiHistoryService.class);
        var chat = new AiChatService(provider, history, new AiCatalogTool(mock(AiCatalogReader.class)),
                new AiCatalogTools(reader, JsonMapper.builder().build(), clock), contexts, new AiTurnResolver(agent));
        chat.completed(new AiChatRequest("quiero reservar"), new AiChatResponse("Oasis 2030-01-02 pendiente", AiChatResponse.AGENT_SOURCE), session);
        verify(history).storeCompleted(eq(session.conversationId()), eq(session.secret()), eq("quiero reservar"),
                argThat(answer -> !answer.contains("Oasis")), eq(AiChatResponse.AGENT_SOURCE));
    }

    static UserReservationView view(UUID id, String status) {
        return new UserReservationView(id, OASIS, "Oasis", ROOM_101, "101", LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 4,
                status, START.plusSeconds(900), new BigDecimal("150.00"), new BigDecimal("300.00"), "PEN", START.plusSeconds(5));
    }
}
