package pe.edu.utp.icastay.ai;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import pe.edu.utp.icastay.ai.agent.AiAgentData;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiChatResponse(String answer, @JsonIgnore String source, pe.edu.utp.icastay.ai.catalog.AiCatalogData catalog,
        AiAgentData.ActionCard action, List<AiAgentData.Reservation> reservations, List<AiAgentData.Link> links) {
    /** History source of agent answers with personal data: stored redacted and never replayed to the model. */
    public static final String AGENT_SOURCE = "icastay-agent-v1";
    /** History source of deterministic catalog/slot answers: replayed only as a placeholder. */
    public static final String RESOLVER_SOURCE = "icastay-resolver-v1";

    public AiChatResponse {
        reservations = reservations == null || reservations.isEmpty() ? null : List.copyOf(reservations);
        links = links == null || links.isEmpty() ? null : List.copyOf(links);
    }
    public AiChatResponse(String answer) { this(answer, null, null); }
    public AiChatResponse(String answer, String source) { this(answer, source, null); }
    public AiChatResponse(String answer, String source, pe.edu.utp.icastay.ai.catalog.AiCatalogData catalog) {
        this(answer, source, catalog, null, null, null);
    }
}
