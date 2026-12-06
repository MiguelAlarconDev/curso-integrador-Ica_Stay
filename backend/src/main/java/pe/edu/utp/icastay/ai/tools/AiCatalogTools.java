package pe.edu.utp.icastay.ai.tools;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Allowlisted read-only tool catalog offered to the model. Execution happens only in {@link AiToolSession}.
 * Schemas are deliberately permissive (no required fields, ranges or additionalProperties=false): Groq validates
 * generated calls against them and answers HTTP 400 on mismatch. Strict validation happens server-side and returns
 * a controlled tool error the model can correct.
 */
@Component
public class AiCatalogTools {
    public static final String SOURCE = "icastay-tools-v1";
    public static final int MAX_CALLS = 6;
    public static final ZoneId LIMA = pe.edu.utp.icastay.reservation.ReservationLimits.BUSINESS_ZONE;
    static final Set<String> NAMES = Set.of("search_hotels", "get_hotel_details", "get_room_types",
            "check_availability", "calculate_price");

    final AiToolReader reader;
    final ObjectMapper mapper;
    final Clock clock;
    private final List<Map<String, Object>> definitions;

    @Autowired
    public AiCatalogTools(AiToolReader reader, ObjectMapper mapper) { this(reader, mapper, Clock.systemUTC()); }

    public AiCatalogTools(AiToolReader reader, ObjectMapper mapper, Clock clock) {
        this.reader = reader; this.mapper = mapper; this.clock = clock;
        var hotelId = Map.<String, Object>of("type", "string", "description",
                "UUID devuelto por una herramienta o el hotel seleccionado del contexto. Omítelo para usar el contexto");
        var date = Map.<String, Object>of("type", "string", "description", "Fecha AAAA-MM-DD. Omítela para usar el contexto");
        var guests = Map.<String, Object>of("type", "integer", "description", "Huéspedes por habitación (1 a "
                + pe.edu.utp.icastay.reservation.ReservationLimits.MAX_GUESTS + ")");
        var budget = Map.<String, Object>of("type", "number", "description", "Presupuesto máximo por noche indicado por el usuario");
        var city = Map.<String, Object>of("type", "string", "description", "Ciudad indicada por el usuario");
        this.definitions = List.of(
                tool("search_hotels", "Lista hoteles activos registrados en IcaStay (5 por página). Sin filtros devuelve todos.",
                        Map.of("city", city, "name", Map.of("type", "string"), "page", Map.of("type", "integer"),
                                "guests", guests, "max_price_per_night", budget)),
                tool("get_hotel_details", "Dirección y descripción publicadas de un hotel activo.", Map.of("hotel_id", hotelId)),
                tool("get_room_types", "Hasta 3 habitaciones activas con capacidad y precio por noche. No confirma disponibilidad.",
                        Map.of("hotel_id", hotelId)),
                tool("check_availability", "Disponibilidad real para fechas y huéspedes. Sin hotel_id busca en la ciudad o en todos "
                        + "los hoteles (máximo 3). Filtra por presupuesto si se indica.", Map.of("hotel_id", hotelId, "city", city,
                        "check_in", date, "check_out", date, "guests", guests, "max_price_per_night", budget)),
                tool("calculate_price", "Total de la estancia: precio por noche × noches de una habitación disponible. "
                        + "Sin room_id elige la habitación disponible más económica dentro del presupuesto.",
                        Map.of("hotel_id", hotelId, "room_id", Map.of("type", "string", "description", "UUID de habitación devuelto antes; opcional"),
                                "check_in", date, "check_out", date, "guests", guests, "max_price_per_night", budget)));
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties) {
        return Map.of("type", "function", "function", Map.of("name", name, "description", description,
                "parameters", Map.of("type", "object", "properties", properties)));
    }

    public List<Map<String, Object>> definitions() { return definitions; }

    public AiToolSession newSession() { return newSession(AiConversationContext.EMPTY); }

    public AiToolSession newSession(AiConversationContext context) {
        return new AiToolSession(this, context == null ? AiConversationContext.EMPTY : context);
    }

    /** Calendar date in Peru, used for relative dates and stay validation. */
    public LocalDate today() { return LocalDate.now(clock.withZone(LIMA)); }
}
