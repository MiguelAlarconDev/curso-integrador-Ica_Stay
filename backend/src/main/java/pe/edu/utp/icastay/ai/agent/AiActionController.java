package pe.edu.utp.icastay.ai.agent;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.AiChatService;
import pe.edu.utp.icastay.ai.AiSessionService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.auth.AuthenticatedUser;

/**
 * The only write path of the assistant: an explicit button press on a confirmation card. Requires a USER JWT
 * (SecurityConfig), the same signed AI session cookie that received the card (Origin-checked by AiCookieCsrfFilter)
 * and the feature flag. The model is never involved.
 */
@RestController
@RequestMapping("/api/v1/ai/actions")
public class AiActionController {
    private final AiReservationAgent agent;
    private final AiSessionService sessions;
    private final AiChatService chat;

    public AiActionController(AiReservationAgent agent, AiSessionService sessions) { this(agent, sessions, null); }

    @org.springframework.beans.factory.annotation.Autowired
    public AiActionController(AiReservationAgent agent, AiSessionService sessions, AiChatService chat) {
        this.agent = agent;
        this.sessions = sessions;
        this.chat = chat;
    }

    /**
     * 04.4.4 «Reservar» on an availability card: prepares the usual confirmation card for that exact room without a
     * text message or a model call. Requires a USER JWT (SecurityConfig) and the signed AI session that showed the card
     * (Origin-checked). Never writes a reservation; with writes disabled it explains how to book from the hotel page.
     */
    @PostMapping(value = "/prepare", consumes = "application/json", produces = "application/json")
    public ResponseEntity<AiChatResponse> prepare(@RequestBody AiRoomSelection selection,
            @AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest request) {
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        if (chat == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        var session = sessions.read(request).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var answer = chat.agentStep(session, user, (actor, tools) -> agent.prepareFromCard(actor, tools, selection.hotelId(),
                selection.roomId(), selection.checkIn(), selection.checkOut(), selection.guests()));
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(answer);
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<AiAgentData.ConfirmResult> confirm(@PathVariable String id,
            @AuthenticationPrincipal AuthenticatedUser user, HttpServletRequest request) {
        if (!agent.writesEnabled()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var session = sessions.read(request).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        var actor = new AiReservationAgent.Actor(user.id(), user.role(), AnonymousOwnerReference.derive(session.secret()),
                session.conversationId());
        var result = agent.confirm(id, actor);
        return ResponseEntity.status(result.status().http).header("Cache-Control", "no-store").body(result);
    }
}
