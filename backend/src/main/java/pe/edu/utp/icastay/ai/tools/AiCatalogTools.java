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

/** Allowlisted read-only tool catalog offered to the model. Execution happens only in {@link AiToolSession}. */
@Component
public class AiCatalogTools {
    public static final String SOURCE = "icastay-tools-v1";
    public static final int MAX_CALLS = 6;
    static final Set<String> NAMES = Set.of("search_hotels", "get_hotel_details", "get_room_types",
            "check_availability", "calculate_price");
    private static final ZoneId LIMA = ZoneId.of("America/Lima");

    final AiToolReader reader;
    final ObjectMapper mapper;
    final Clock clock;
    private final List<Map<String, Object>> definitions;

    @Autowired
    public AiCatalogTools(AiToolReader reader, ObjectMapper mapper) { this(reader, mapper, Clock.systemUTC()); }

    AiCatalogTools(AiToolReader reader, ObjectMapper mapper, Clock clock) {
        this.reader = reader; this.mapper = mapper; this.clock = clock;
        var hotelId = Map.<String, Object>of("type", "string", "description", "UUID devuelto por otra herramienta en esta consulta");
        var date = Map.<String, Object>of("type", "string", "description", "Fecha AAAA-MM-DD");
        var guests = Map.<String, Object>of("type", "integer", "minimum", 1,
                "maximum", pe.edu.utp.icastay.reservation.ReservationLimits.MAX_GUESTS);
        this.definitions = List.of(
                tool("search_hotels", "Lista hoteles activos registrados en IcaStay (5 por página). Sin filtros devuelve todos; "
                        + "usa city o name solo si el usuario los menciona.", Map.of(
                        "city", Map.of("type", "string", "maxLength", 120),
                        "name", Map.of("type", "string", "maxLength", 180),
                        "page", Map.of("type", "integer", "minimum", 0, "maximum", 20)), List.of()),
                tool("get_hotel_details", "Datos públicos de un hotel activo: nombre, ciudad, dirección y descripción.",
                        Map.of("hotel_id", hotelId), List.of("hotel_id")),
                tool("get_room_types", "Hasta 3 habitaciones activas con capacidad y precio por noche. No confirma disponibilidad.",
                        Map.of("hotel_id", hotelId), List.of("hotel_id")),
                tool("check_availability", "Disponibilidad real para fechas y huéspedes por habitación. Sin hotel_id busca "
                        + "en la ciudad indicada o en todos los hoteles (máximo 3).", Map.of(
                        "hotel_id", hotelId, "city", Map.of("type", "string", "maxLength", 120),
                        "check_in", date, "check_out", date, "guests", guests), List.of("check_in", "check_out", "guests")),
                tool("calculate_price", "Total estimado de una habitación disponible: precio por noche por número de noches.",
                        Map.of("hotel_id", hotelId, "room_id", Map.of("type", "string", "description", "UUID de habitación devuelto en esta consulta"),
                                "check_in", date, "check_out", date, "guests", guests),
                        List.of("hotel_id", "room_id", "check_in", "check_out", "guests")));
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties, List<String> required) {
        return Map.of("type", "function", "function", Map.of("name", name, "description", description,
                "parameters", Map.of("type", "object", "properties", properties, "required", required,
                        "additionalProperties", false)));
    }

    public List<Map<String, Object>> definitions() { return definitions; }

    public AiToolSession newSession() { return new AiToolSession(this); }

    /** Local calendar date offered to the model to resolve relative dates. */
    public LocalDate today() { return LocalDate.now(clock.withZone(LIMA)); }
}
