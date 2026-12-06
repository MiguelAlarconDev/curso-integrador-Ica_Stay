package pe.edu.utp.icastay.ai;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AiChatService {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AiChatService.class);
    private final AiProvider provider;
    private final pe.edu.utp.icastay.ai.history.AiHistoryService history;
    private final pe.edu.utp.icastay.ai.catalog.AiCatalogTool catalog;
    private final pe.edu.utp.icastay.ai.tools.AiCatalogTools tools;

    public AiChatService(AiProvider provider, pe.edu.utp.icastay.ai.history.AiHistoryService history,
            pe.edu.utp.icastay.ai.catalog.AiCatalogTool catalog) {
        this(provider, history, catalog, (pe.edu.utp.icastay.ai.tools.AiCatalogTools) null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AiChatService(AiProvider provider, pe.edu.utp.icastay.ai.history.AiHistoryService history,
            pe.edu.utp.icastay.ai.catalog.AiCatalogTool catalog,
            org.springframework.beans.factory.ObjectProvider<pe.edu.utp.icastay.ai.tools.AiCatalogTools> tools) {
        this(provider, history, catalog, tools.getIfAvailable());
    }

    public AiChatService(AiProvider provider, pe.edu.utp.icastay.ai.history.AiHistoryService history,
            pe.edu.utp.icastay.ai.catalog.AiCatalogTool catalog, pe.edu.utp.icastay.ai.tools.AiCatalogTools tools) {
        this.provider = provider;
        this.history = history;
        this.catalog = catalog;
        this.tools = tools;
    }

    public AiChatResponse chat(AiChatRequest request, AiSessionService.Session session) {
        if (request == null || request.message() == null || request.message().isBlank()
                || request.message().length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "message debe contener entre 1 y 1000 caracteres y no estar en blanco");
        }
        checkInterrupted();
        boolean toolCalling = tools != null && provider.supportsTools();
        // Complete deterministic queries and refusals keep the existing catalog path; tools only fill gaps.
        var verified = toolCalling ? catalog.response(request.message(), true) : catalog.response(request.message());
        checkInterrupted();
        if (verified.isPresent()) return verified.get();
        var previous = history.findActive(session.conversationId(), session.secret(), 0, 5);
        var turns = previous.available() ? previous.content().stream()
                .filter(item -> AiHistoryPrivacy.mayStore(item.question(), item.answer()))
                .map(item -> new OllamaContextTurn(item.question(),
                        ("icastay-public-catalog-v1".equals(item.model())
                                || pe.edu.utp.icastay.ai.tools.AiCatalogTools.SOURCE.equals(item.model()))
                                ? "Consulta anterior al catálogo; datos comerciales omitidos. Requieren una consulta nueva."
                                : item.answer())).toList() : java.util.List.<OllamaContextTurn>of();
        checkInterrupted();
        String message = request.message().strip();
        var answer = toolCalling ? provider.chatWithTools(message, turns, tools.newSession())
                : new AiChatResponse(turns.isEmpty() ? provider.chat(message) : provider.chat(message, turns));
        checkInterrupted();
        return answer;
    }

    public void completed(AiChatRequest request, AiChatResponse response, AiSessionService.Session session) {
        if (Thread.currentThread().isInterrupted()) {
            LOG.info("AI_HISTORY result=SKIPPED_INTERRUPTED");
            return;
        }
        if (!AiHistoryPrivacy.mayStore(request.message(), response.answer())) {
            LOG.info("AI_HISTORY result=SKIPPED_PRIVACY");
            return;
        }
        history.storeCompleted(session.conversationId(), session.secret(), request.message().strip(), response.answer(),
                response.source() == null ? provider.model() : response.source());
    }

    private void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "La consulta fue interrumpida");
    }
}
