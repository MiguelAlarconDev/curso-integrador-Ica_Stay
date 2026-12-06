package pe.edu.utp.icastay.ai.tools;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.FieldType;
import org.springframework.data.mongodb.core.mapping.MongoId;

/**
 * MongoDB form of {@link AiConversationContext}. Identifiers and amounts are strings so the stored shape does not
 * depend on driver UUID/decimal codecs. expiresAt carries the TTL index (see {@link AiAgentIndexes}).
 */
@Document(collection = AiConversationContextDocument.COLLECTION)
record AiConversationContextDocument(@MongoId(FieldType.STRING) String id, int schemaVersion, String ownerReference,
        String conversationId, String city, String hotelId, String hotelName, String hotelCity, String checkIn,
        String checkOut, Integer guests, String budgetPerNight, List<String> awaiting, List<OptionDocument> options,
        String roomId, String roomNumber, String intent, String userRef, String pendingAction,
        Instant updatedAt, Instant expiresAt) {
    static final String COLLECTION = "ai_conversation_contexts";
    static final int SCHEMA_VERSION = 1;

    record OptionDocument(String id, String name, String city) {}

    static String id(String owner, String conversationId) {
        if (owner == null || !owner.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Propietario inválido");
        UUID.fromString(conversationId);
        return owner + ":" + conversationId;
    }

    static AiConversationContextDocument of(String owner, String conversationId, AiConversationContext context,
            Instant now, Instant expiresAt) {
        return new AiConversationContextDocument(id(owner, conversationId), SCHEMA_VERSION, owner, conversationId,
                context.city(), text(context.hotelId()), context.hotelName(), context.hotelCity(), context.checkIn(),
                context.checkOut(), context.guests(), context.budgetPerNight() == null ? null : context.budgetPerNight().toPlainString(),
                context.awaiting(), context.options().stream().map(option -> new OptionDocument(option.id().toString(),
                        option.name(), option.city())).toList(), text(context.roomId()), context.roomNumber(), context.intent(),
                context.userRef(), context.pendingAction(), now, expiresAt);
    }

    AiConversationContext context() {
        return new AiConversationContext(city, uuid(hotelId), hotelName, hotelCity, checkIn, checkOut, guests,
                budgetPerNight == null ? null : new BigDecimal(budgetPerNight), awaiting,
                options == null ? List.of() : options.stream().map(option -> new AiConversationContext.Option(
                        UUID.fromString(option.id()), option.name(), option.city())).toList(),
                uuid(roomId), roomNumber, intent, userRef, pendingAction);
    }

    private static String text(UUID value) { return value == null ? null : value.toString(); }
    private static UUID uuid(String value) { return value == null ? null : UUID.fromString(value); }

    @Override public String toString() { return "AiConversationContextDocument[omitido]"; }
}
