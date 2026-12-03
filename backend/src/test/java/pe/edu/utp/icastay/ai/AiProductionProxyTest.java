package pe.edu.utp.icastay.ai;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.List;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import pe.edu.utp.icastay.ai.history.AiHistoryService;

@SpringJUnitWebConfig(AiChatEndpointTest.Config.class)
@TestPropertySource(properties = {
        "icastay.cors.allowed-origin=https://icastay-frontend.vercel.app",
        "icastay.ai.session.secure=true",
        "icastay.ai.session.signing-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
})
class AiProductionProxyTest {
    private static final String ORIGIN = "https://icastay-frontend.vercel.app";
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @Autowired OllamaClient provider;
    @Autowired AiHistoryService history;
    @Autowired AiSessionService sessions;
    private MockMvc mvc;

    @BeforeEach void setup() {
        reset(provider, history);
        when(provider.chat(anyString())).thenReturn("Consulta el catálogo");
        when(provider.model()).thenReturn("test-model");
        when(history.findActive(anyString(), anyString(), anyInt(), anyInt()))
                .thenReturn(new AiHistoryService.HistoryPage(true, List.of(), 0, 50, false));
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    @Test void preservesSignedHostOnlyCookieAndHistoryWithProxyBrowserHeaders() throws Exception {
        var response = mvc.perform(post("/api/v1/ai/chat").header("Origin", ORIGIN)
                .header("Sec-Fetch-Site", "same-origin").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hola\"}")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store")).andReturn().getResponse();
        String setCookie = response.getHeader("Set-Cookie");
        for (String attribute : List.of("HttpOnly", "Secure", "SameSite=Lax", "Path=/api/v1/ai", "Max-Age=2592000")) {
            assertTrue(setCookie.contains(attribute));
        }
        assertFalse(setCookie.contains("Domain="));
        var cookie = new Cookie(AiSessionService.COOKIE_NAME, AiSessionServiceTest.value(setCookie));
        var session = sessions.decode(cookie.getValue()).orElseThrow();
        mvc.perform(get("/api/v1/ai/conversations/current").cookie(cookie)
                .header("Sec-Fetch-Site", "same-origin")).andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(session.conversationId()));
        mvc.perform(post("/api/v1/ai/chat").cookie(cookie).header("Origin", ORIGIN)
                .header("Sec-Fetch-Site", "same-origin").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hola otra vez\"}")).andExpect(status().isOk());
        verify(history, times(2)).storeCompleted(eq(session.conversationId()), eq(session.secret()), anyString(), anyString(), eq("test-model"));
    }

    @Test void proxyDoesNotRelaxCsrfOrTrustForwardedOrigin() throws Exception {
        var cookie = new Cookie(AiSessionService.COOKIE_NAME, AiSessionServiceTest.value(sessions.cookie(sessions.create())));
        for (String origin : List.of("https://evil.example", "null", "https://icastay-backend.onrender.com")) {
            mvc.perform(post("/api/v1/ai/chat").cookie(cookie).header("Origin", origin)
                    .header("Sec-Fetch-Site", "same-origin").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"message\":\"Hola\"}")).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v1/ai/chat").cookie(cookie).header("X-Forwarded-Origin", ORIGIN)
                .header("Sec-Fetch-Site", "same-origin").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hola\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/ai/chat").cookie(cookie).header("Origin", ORIGIN)
                .header("Sec-Fetch-Site", "cross-site").contentType(MediaType.APPLICATION_JSON)
                .content("{\"message\":\"Hola\"}")).andExpect(status().isForbidden());
        verifyNoInteractions(provider, history);
    }
}
