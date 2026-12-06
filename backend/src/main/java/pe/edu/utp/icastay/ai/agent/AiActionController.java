package pe.edu.utp.icastay.ai.agent;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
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

    public AiActionController(AiReservationAgent agent, AiSessionService sessions) {
        this.agent = agent;
        this.sessions = sessions;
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
