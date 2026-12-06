package pe.edu.utp.icastay.ai.agent;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.reservation.ReservationLimits;
import tools.jackson.databind.JsonNode;

/**
 * 04.4.4 Body of POST /api/v1/ai/actions/prepare: the room the user pressed «Reservar» on. Only shape is validated here;
 * the agent verifies hotel, room, dates, availability and price again against the catalog.
 */
public record AiRoomSelection(UUID hotelId, UUID roomId, String checkIn, String checkOut, int guests) {
    private static final Set<String> FIELDS = Set.of("hotelId", "roomId", "checkIn", "checkOut", "guests");
    private static final Pattern UUID_TEXT = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    // Reject JSON coercion and unknown fields: the body comes from a button, never from free text.
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AiRoomSelection fromJson(JsonNode body) {
        if (body == null || !body.isObject() || body.size() != FIELDS.size()) throw invalid();
        for (var entry : body.properties()) if (!FIELDS.contains(entry.getKey())) throw invalid();
        var guests = body.get("guests");
        if (!guests.isIntegralNumber() || guests.asLong() < 1 || guests.asLong() > ReservationLimits.MAX_GUESTS) throw invalid();
        return new AiRoomSelection(uuid(body.get("hotelId")), uuid(body.get("roomId")), date(body.get("checkIn")),
                date(body.get("checkOut")), guests.asInt());
    }

    private static UUID uuid(JsonNode value) {
        if (!value.isTextual() || !UUID_TEXT.matcher(value.stringValue()).matches()) throw invalid();
        return UUID.fromString(value.stringValue());
    }

    private static String date(JsonNode value) {
        if (!value.isTextual() || !DATE.matcher(value.stringValue()).matches()) throw invalid();
        return value.stringValue();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Selección de habitación inválida");
    }
}
