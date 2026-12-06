package pe.edu.utp.icastay.ai.tools;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Structured search criteria of one conversation, captured only from validated tool arguments and results.
 * Never stores prices or availability: those are always queried again.
 */
public record AiConversationContext(String city, UUID hotelId, String hotelName, String hotelCity,
        String checkIn, String checkOut, Integer guests, BigDecimal budgetPerNight) {
    public static final AiConversationContext EMPTY = new AiConversationContext(null, null, null, null, null, null, null, null);

    @Override public String toString() { return "AiConversationContext[omitido]"; }
}
