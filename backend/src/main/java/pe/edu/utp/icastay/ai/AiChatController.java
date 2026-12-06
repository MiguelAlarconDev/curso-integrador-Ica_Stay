package pe.edu.utp.icastay.ai;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/ai")
public class AiChatController {
    private final AiChatService service;
    private final AiSessionService sessions;
    private final AiHistoryService history;
    private final ObjectMapper mapper;
    private final org.springframework.beans.factory.ObjectProvider<pe.edu.utp.icastay.ai.agent.AiReservationActionStore> actions;

    public AiChatController(AiChatService service, AiSessionService sessions, AiHistoryService history, ObjectMapper mapper) {
        this(service, sessions, history, mapper, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AiChatController(AiChatService service, AiSessionService sessions, AiHistoryService history, ObjectMapper mapper,
            org.springframework.beans.factory.ObjectProvider<pe.edu.utp.icastay.ai.agent.AiReservationActionStore> actions) {
        this.service = service;
        this.sessions = sessions;
        this.history = history;
        this.mapper = mapper;
        this.actions = actions;
    }

    /**
     * 04.4.1 New conversation: keeps the anonymous owner (cookie secret) and issues a new signed conversation id, so
     * history, structured criteria and cards of the previous conversation are no longer reachable. Pending
     * confirmations of that conversation become STALE. Nothing is deleted: MongoDB TTL policies stay as they are.
     */
    @org.springframework.web.bind.annotation.PostMapping(value = "/conversations", produces = "application/json")
    public org.springframework.http.ResponseEntity<java.util.Map<String, String>> newConversation(HttpServletRequest request) {
        var previous = sessions.read(request);
        var next = previous.map(sessions::renew).orElseGet(sessions::create);
        previous.ifPresent(old -> {
            var store = actions == null ? null : actions.getIfAvailable();
            if (store == null) return;
            try {
                store.expireConversation(pe.edu.utp.icastay.ai.history.AnonymousOwnerReference.derive(old.secret()), old.conversationId());
            } catch (RuntimeException unavailable) {
                // Still safe: confirmations are scoped to the cookie's conversation id, which no longer matches.
                org.slf4j.LoggerFactory.getLogger(AiChatController.class).warn("AI_CONVERSATION result=EXPIRE_UNAVAILABLE");
            }
        });
        org.slf4j.LoggerFactory.getLogger(AiChatController.class).info("AI_CONVERSATION result=NEW previous={}", previous.isPresent());
        return org.springframework.http.ResponseEntity.status(HttpStatus.CREATED).header("Cache-Control", "no-store")
                .header("Set-Cookie", sessions.cookie(next)).body(java.util.Map.of("conversationId", next.conversationId()));
    }

    public void chat(AiChatRequest request, HttpServletRequest httpRequest, HttpServletResponse response) throws IOException {
        chat(request, httpRequest, response, null);
    }

    @PostMapping(value = "/chat", consumes = "application/json", produces = "application/json")
    public void chat(@RequestBody AiChatRequest request, HttpServletRequest httpRequest, HttpServletResponse response,
            @org.springframework.security.core.annotation.AuthenticationPrincipal pe.edu.utp.icastay.auth.AuthenticatedUser user) throws IOException {
        var session = sessions.read(httpRequest).orElseGet(sessions::create);
        // Anonymous chat keeps the original call; a JWT (optional) only enables the reservation agent.
        var answer = user == null ? service.chat(request, session) : service.chat(request, session, user);
        byte[] json = mapper.writeValueAsBytes(answer);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.addHeader("Set-Cookie", sessions.cookie(session));
        // Only persist after a successful write/flush. A detected client disconnect throws IOException.
        // A TCP flush is not an acknowledgement by the browser; undetected disconnects remain possible.
        response.getOutputStream().write(json);
        response.flushBuffer();
        service.completed(request, answer, session);
    }

    @GetMapping("/conversations/current")
    public AiConversationPage current(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, HttpServletRequest request, HttpServletResponse response) {
        if (page < 0 || page > 1000 || size < 1 || size > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paginación inválida");
        response.setHeader("Cache-Control", "no-store");
        var session = sessions.read(request);
        if (session.isEmpty()) {
            // A concurrent POST can issue a fresh session. A late GET must never clear it.
            return new AiConversationPage(null, java.util.List.of(), page, size, false);
        }
        var historyPage = history.findActive(session.get().conversationId(), session.get().secret(), page, size);
        if (!historyPage.available()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "El historial no está disponible temporalmente");
        var content = historyPage.content().stream().map(item -> new AiConversationPage.Exchange(
                item.question(), item.answer(), item.createdAt(), item.expiresAt())).toList();
        return new AiConversationPage(session.get().conversationId(), content, page, size, historyPage.hasNext());
    }
}
