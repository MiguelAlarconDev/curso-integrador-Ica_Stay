package pe.edu.utp.icastay.ai.tools;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Structured state of one conversation, captured only from validated user input, tool arguments and tool results.
 * Never stores prices or availability: those are always queried again.
 *
 * @param awaiting fields the assistant asked for in its last answer (resolves bare replies such as «4»)
 * @param options  hotels listed in the last catalog answer, in display order (resolves «el segundo» or a name)
 * @param roomId   room of the last verified quote, used only to prepare a booking that is revalidated later
 * @param intent   last catalog intent (SEARCH, AVAILABILITY, PRICE, BOOK)
 * @param userRef  hash of the authenticated user that owns reservation state; reservation fields reset on mismatch
 * @param pendingAction confirmation id of the last proposal card still awaiting the user
 */
public record AiConversationContext(String city, UUID hotelId, String hotelName, String hotelCity,
        String checkIn, String checkOut, Integer guests, BigDecimal budgetPerNight,
        List<String> awaiting, List<Option> options, UUID roomId, String roomNumber, String intent,
        String userRef, String pendingAction) {
    public static final AiConversationContext EMPTY = new AiConversationContext(null, null, null, null, null, null, null, null);
    static final int MAX_OPTIONS = 5;

    /** A hotel (city present) or another choice such as a reservation (city null); only hotels become verified ids. */
    public record Option(UUID id, String name, String city) {
        public boolean hotel() { return city != null; }
        @Override public String toString() { return "Option[omitida]"; }
    }

    public AiConversationContext {
        awaiting = awaiting == null ? List.of() : List.copyOf(awaiting.stream().limit(6).toList());
        options = options == null ? List.of() : List.copyOf(options.stream().limit(MAX_OPTIONS).toList());
    }

    public AiConversationContext(String city, UUID hotelId, String hotelName, String hotelCity,
            String checkIn, String checkOut, Integer guests, BigDecimal budgetPerNight) {
        this(city, hotelId, hotelName, hotelCity, checkIn, checkOut, guests, budgetPerNight,
                List.of(), List.of(), null, null, null, null, null);
    }

    /** Same criteria without reservation-specific state, used when the authenticated user changes. */
    public AiConversationContext withoutUserState() {
        return new AiConversationContext(city, hotelId, hotelName, hotelCity, checkIn, checkOut, guests, budgetPerNight,
                awaiting, options, roomId, roomNumber, intent, null, null);
    }

    public AiConversationContext withPendingAction(String actionId, String owner) {
        return new AiConversationContext(city, hotelId, hotelName, hotelCity, checkIn, checkOut, guests, budgetPerNight,
                awaiting, options, roomId, roomNumber, intent, owner, actionId);
    }

    @Override public String toString() { return "AiConversationContext[omitido]"; }
}
