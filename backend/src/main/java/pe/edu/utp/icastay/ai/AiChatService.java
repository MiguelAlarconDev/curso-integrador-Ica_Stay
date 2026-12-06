package pe.edu.utp.icastay.ai;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.agent.AiReservationAgent;
import pe.edu.utp.icastay.ai.agent.AiTurnResolver;
import pe.edu.utp.icastay.ai.catalog.AiCatalogTool;
import pe.edu.utp.icastay.ai.history.AiHistoryService;
import pe.edu.utp.icastay.ai.history.AnonymousOwnerReference;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContextStore;
import pe.edu.utp.icastay.auth.AuthenticatedUser;

@Service
public class AiChatService {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AiChatService.class);
    static final String REDACTED_AGENT_ANSWER = "Respuesta con datos personales de reservas: no se guarda en el historial.";
    private final AiProvider provider;
    private final AiHistoryService history;
    private final AiCatalogTool catalog;
    private final AiCatalogTools tools;
    private final AiConversationContextStore contexts;
    /** 04.3 deterministic layer and intent routing. Null keeps the 04.2 behavior (used by older unit tests). */
    private final AiTurnResolver resolver;

    public AiChatService(AiProvider provider, AiHistoryService history, AiCatalogTool catalog) {
        this(provider, history, catalog, (AiCatalogTools) null);
    }

    public AiChatService(AiProvider provider, AiHistoryService history, AiCatalogTool catalog, AiCatalogTools tools) {
        this(provider, history, catalog, tools, new AiConversationContextStore());
    }

    public AiChatService(AiProvider provider, AiHistoryService history, AiCatalogTool catalog, AiCatalogTools tools,
            AiConversationContextStore contexts) {
        this(provider, history, catalog, tools, contexts, null);
    }

    @Autowired
    public AiChatService(AiProvider provider, AiHistoryService history, AiCatalogTool catalog,
            ObjectProvider<AiCatalogTools> tools, ObjectProvider<AiConversationContextStore> contexts,
            ObjectProvider<AiTurnResolver> resolver) {
        this(provider, history, catalog, tools.getIfAvailable(), contexts.getIfAvailable(), resolver.getIfAvailable());
    }

    public AiChatService(AiProvider provider, AiHistoryService history, AiCatalogTool catalog, AiCatalogTools tools,
            AiConversationContextStore contexts, AiTurnResolver resolver) {
        this.provider = provider;
        this.history = history;
        this.catalog = catalog;
        this.tools = tools;
        this.contexts = contexts == null ? new AiConversationContextStore() : contexts;
        this.resolver = resolver;
    }

    public AiChatResponse chat(AiChatRequest request, AiSessionService.Session session) {
        return chat(request, session, null);
    }

    public AiChatResponse chat(AiChatRequest request, AiSessionService.Session session, AuthenticatedUser user) {
        if (request == null || request.message() == null || request.message().isBlank()
                || request.message().length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "message debe contener entre 1 y 1000 caracteres y no estar en blanco");
        }
        checkInterrupted();
        String message = request.message().strip();
        boolean toolCalling = tools != null && provider.supportsTools();
        String owner;
        try { owner = session == null ? null : AnonymousOwnerReference.derive(session.secret()); }
        catch (IllegalArgumentException invalid) { owner = null; } // Unsigned test sessions: in-memory criteria only.
        String conversation = session == null ? null : session.conversationId();
        var toolSession = toolCalling ? tools.newSession(contexts.find(owner, conversation)) : null;
        var actor = new AiReservationAgent.Actor(user == null ? null : user.id(), user == null ? null : user.role(),
                owner, conversation);
        try {
            if (toolSession != null && toolSession.pendingAction() != null
                    && (actor.userRef() == null || !actor.userRef().equals(toolSession.userRef()))) {
                toolSession.applyPendingAction(null, null); // Reservation state never crosses accounts.
            }
            if (toolSession != null && resolver != null) {
                // Short replies, simple catalog requests and every reservation intent: no model call.
                var resolved = resolver.resolve(message, toolSession, actor);
                if (resolved.isPresent()) return resolved.get();
            }
            // Refusals and policy answers stay deterministic; with tools, catalog searches keep conversation criteria.
            var verified = toolCalling ? catalog.response(message, true) : catalog.response(message);
            checkInterrupted();
            if (verified.isPresent()) return verified.get();
            var turns = turns(session);
            checkInterrupted();
            AiChatResponse answer;
            boolean catalogTurn = toolSession != null && (resolver == null || AiTurnResolver.lodgingIntent(message)
                    || !toolSession.awaiting().isEmpty() && toolSession.hasCatalogCriteria());
            if (catalogTurn) {
                // Structured criteria (city, hotel, dates, guests, budget) survive turns; prices are always re-queried.
                answer = provider.chatWithTools(message, turns, toolSession);
            } else {
                // Tourism and open questions: no tool definitions and no catalog prompt (fewer input tokens).
                answer = new AiChatResponse(turns.isEmpty() ? provider.chat(message) : provider.chat(message, turns));
            }
            checkInterrupted();
            return answer;
        } finally {
            // Persist criteria even when the provider fails (429, timeout): the next turn does not ask again.
            if (toolSession != null) contexts.save(owner, conversation, toolSession.context());
        }
    }

    /**
     * 04.4.4 Deterministic agent step outside a text turn (the «Reservar» button): runs on the same structured context
     * of the signed conversation, with the same account guard as {@link #chat}, saves it afterwards and never calls the
     * model. Not stored in the history: agent answers carry personal data.
     */
    public AiChatResponse agentStep(AiSessionService.Session session, AuthenticatedUser user,
            java.util.function.BiFunction<AiReservationAgent.Actor, pe.edu.utp.icastay.ai.tools.AiToolSession, AiChatResponse> step) {
        if (tools == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "El asistente no está disponible");
        String owner = AnonymousOwnerReference.derive(session.secret());
        String conversation = session.conversationId();
        var toolSession = tools.newSession(contexts.find(owner, conversation));
        var actor = new AiReservationAgent.Actor(user == null ? null : user.id(), user == null ? null : user.role(), owner, conversation);
        if (toolSession.pendingAction() != null && (actor.userRef() == null || !actor.userRef().equals(toolSession.userRef()))) {
            toolSession.applyPendingAction(null, null); // Reservation state never crosses accounts.
        }
        try { return step.apply(actor, toolSession); }
        finally { contexts.save(owner, conversation, toolSession.context()); }
    }

    private java.util.List<OllamaContextTurn> turns(AiSessionService.Session session) {
        var previous = history.findActive(session.conversationId(), session.secret(), 0, 5);
        if (!previous.available()) return java.util.List.of();
        return previous.content().stream()
                .filter(item -> AiHistoryPrivacy.mayStore(item.question(), item.answer()))
                .map(item -> new OllamaContextTurn(item.question(),
                        ("icastay-public-catalog-v1".equals(item.model()) || AiCatalogTools.SOURCE.equals(item.model())
                                || AiChatResponse.AGENT_SOURCE.equals(item.model()))
                                ? "Consulta anterior al catálogo; datos comerciales omitidos. Requieren una consulta nueva."
                                : item.answer())).toList();
    }

    public void completed(AiChatRequest request, AiChatResponse response, AiSessionService.Session session) {
        if (Thread.currentThread().isInterrupted()) {
            LOG.info("AI_HISTORY result=SKIPPED_INTERRUPTED");
            return;
        }
        // Agent answers carry the user's reservations; the history belongs to the browser session, not the account.
        String answer = AiChatResponse.AGENT_SOURCE.equals(response.source()) ? REDACTED_AGENT_ANSWER : response.answer();
        if (!AiHistoryPrivacy.mayStore(request.message(), answer)) {
            LOG.info("AI_HISTORY result=SKIPPED_PRIVACY");
            return;
        }
        history.storeCompleted(session.conversationId(), session.secret(), request.message().strip(), answer,
                response.source() == null ? provider.model() : response.source());
    }

    private void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "La consulta fue interrumpida");
    }
}
