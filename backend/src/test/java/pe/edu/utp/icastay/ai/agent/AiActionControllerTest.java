package pe.edu.utp.icastay.ai.agent;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiCookieCsrfFilter;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.auth.AuthenticatedUser;

/** 04.3: confirmation endpoint requires the flag, a JWT user, the AI cookie and a same-origin request. */
class AiActionControllerTest {
    final AiSessionService sessions = new AiSessionService("", false, "http://localhost:4200");
    final AuthenticatedUser guest = new AuthenticatedUser(UUID.randomUUID(), "g@example.test", "USER");

    MockHttpServletRequest withCookie(AiSessionService.Session session) {
        var request = new MockHttpServletRequest("POST", "/api/v1/ai/actions/x/confirm");
        String value = sessions.cookie(session).split(";")[0].split("=", 2)[1];
        request.setCookies(new Cookie(AiSessionService.COOKIE_NAME, value));
        return request;
    }

    @Test void flagUserAndSessionAreRequired() {
        var agent = mock(AiReservationAgent.class);
        var controller = new AiActionController(agent, sessions);
        var session = sessions.create();
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> controller.confirm("id", guest, withCookie(session))).getStatusCode().value());
        when(agent.writesEnabled()).thenReturn(true);
        assertEquals(401, assertThrows(ResponseStatusException.class, () -> controller.confirm("id", null, withCookie(session))).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> controller.confirm("id", guest,
                new MockHttpServletRequest("POST", "/api/v1/ai/actions/id/confirm"))).getStatusCode().value());
        when(agent.confirm(eq("id"), any())).thenReturn(new AiAgentData.ConfirmResult(AiAgentData.Outcome.PRICE_CHANGED, "m", null, null, null, List.of()));
        var response = controller.confirm("id", guest, withCookie(session));
        assertEquals(409, response.getStatusCode().value());
        verify(agent).confirm(eq("id"), argThat(actor -> actor.userId().equals(guest.id())
                && actor.conversationId().equals(session.conversationId())));
    }

    @Test void crossSiteConfirmationsAreRejected() throws Exception {
        var filter = new AiCookieCsrfFilter("http://localhost:4200");
        var request = new MockHttpServletRequest("POST", "/api/v1/ai/actions/" + UUID.randomUUID() + "/confirm");
        request.addHeader("Origin", "https://evil.example");
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertEquals(403, response.getStatus());
        var noOrigin = new MockHttpServletRequest("POST", "/api/v1/ai/actions/" + UUID.randomUUID() + "/confirm");
        noOrigin.setCookies(new Cookie(AiSessionService.COOKIE_NAME, "x"));
        var second = new MockHttpServletResponse();
        filter.doFilter(noOrigin, second, new MockFilterChain());
        assertEquals(403, second.getStatus());
    }
}
