package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import jakarta.servlet.http.Cookie;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiChatController;
import pe.edu.utp.icastay.ai.AiChatService;
import pe.edu.utp.icastay.ai.AiCookieCsrfFilter;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.ai.tools.AiConversationContext;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.reservation.ReservationService;
import tools.jackson.databind.json.JsonMapper;

/** 04.4.1: a new conversation keeps the anonymous owner, isolates context and invalidates pending cards. */
class AiNewConversationTest {
    final AiSessionService sessions = new AiSessionService("", false, "http://localhost:4200");
    final InMemoryAiReservationActionStore store = new InMemoryAiReservationActionStore();

    @SuppressWarnings("unchecked")
    AiChatController controller() {
        ObjectProvider<AiReservationActionStore> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(store);
        return new AiChatController(mock(AiChatService.class), sessions, mock(AiHistoryService.class), JsonMapper.builder().build(), provider);
    }

    MockHttpServletRequest request(String setCookie) {
        var request = new MockHttpServletRequest("POST", "/api/v1/ai/conversations");
        if (setCookie != null) request.setCookies(new Cookie(AiSessionService.COOKIE_NAME, setCookie.split(";")[0].split("=", 2)[1]));
        return request;
    }

    AiSessionService.Session read(String setCookie) { return sessions.read(request(setCookie)).orElseThrow(); }

    @Test void newConversationKeepsOwnerIsolatesContextAndExpiresPendingCards() {
        var old = sessions.create();
        String owner = AnonymousOwnerReference.derive(old.secret());
        var guest = UUID.randomUUID();
        var actor = new AiReservationAgent.Actor(guest, "USER", owner, old.conversationId());
        var now = Instant.now();
        var cardId = UUID.randomUUID().toString();
        store.insert(new AiReservationAction(cardId, 1, owner, old.conversationId(), actor.userRef(),
                AiReservationAction.Type.CREATE, AiReservationAction.Status.PENDING, UUID.randomUUID().toString(), "Oasis",
                UUID.randomUUID().toString(), "101", "2030-01-02", "2030-01-04", 2, "150.00", "300.00", "PEN", null, null,
                now, now.plusSeconds(600), null, null, now.plusSeconds(86400)));
        var contexts = new AiConversationContextStore();
        contexts.save(owner, old.conversationId(), new AiConversationContext("Ica", null, null, null, null, null, 4, new BigDecimal("200")));

        var response = controller().newConversation(request(sessions.cookie(old)));
        assertEquals(201, response.getStatusCode().value());
        String cookie = response.getHeaders().getFirst("Set-Cookie");
        var next = read(cookie);
        assertEquals(old.secret(), next.secret(), "Same anonymous owner: the cookie session is preserved");
        assertNotEquals(old.conversationId(), next.conversationId());
        assertEquals(next.conversationId(), response.getBody().get("conversationId"));
        assertEquals(4, UUID.fromString(next.conversationId()).version());
        assertTrue(cookie.contains("HttpOnly") && cookie.contains("Path=/api/v1/ai"));

        // Context: the old conversation keeps its document (TTL, not deleted); the new one starts empty.
        assertEquals(4, contexts.find(owner, old.conversationId()).guests());
        assertSame(AiConversationContext.EMPTY, contexts.find(owner, next.conversationId()));

        // Stale card: marked STALE for the old cookie and invisible for the new conversation.
        var agent = new AiReservationAgent(mock(ReservationService.class), store, true, java.time.Clock.systemUTC());
        var card = store.find(cardId, owner, old.conversationId(), actor.userRef()).orElseThrow();
        assertEquals(AiReservationAction.Status.STALE, card.status());
        assertEquals(AiAgentData.Outcome.STALE, agent.confirm(card.id(), actor).status());
        var fresh = new AiReservationAgent.Actor(guest, "USER", owner, next.conversationId());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> agent.confirm(card.id(), fresh)).getStatusCode().value());
    }

    @Test void withoutCookieAFreshSessionIsIssued() {
        var response = controller().newConversation(request(null));
        assertNotNull(read(response.getHeaders().getFirst("Set-Cookie")).conversationId());
    }

    @Test void crossSiteRequestsAreRejected() throws Exception {
        var filter = new AiCookieCsrfFilter("http://localhost:4200");
        var request = request(sessions.cookie(sessions.create()));
        request.addHeader("Origin", "https://evil.example");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(403, response.getStatus());
    }
}
