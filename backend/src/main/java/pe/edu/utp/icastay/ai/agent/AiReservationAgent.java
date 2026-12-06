package pe.edu.utp.icastay.ai.agent;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.tools.AiConversationContext;
import pe.edu.utp.icastay.ai.tools.AiToolSession;
import pe.edu.utp.icastay.reservation.CreateReservationRequest;
import pe.edu.utp.icastay.reservation.ReservationService;
import pe.edu.utp.icastay.reservation.UserReservationView;

/**
 * Reservation agent. Reads run inside the chat turn; writes only happen in {@link #confirm} after the user presses the
 * confirmation card, never from model output. Reuses ReservationService for every rule (ownership, overlap, 15-minute
 * PENDING_PAYMENT hold, price snapshot). Writes are disabled unless icastay.ai.reservation-writes-enabled=true.
 */
@Service
public class AiReservationAgent {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AiReservationAgent.class);
    static final Duration CONFIRMATION_TTL = Duration.ofMinutes(10), RETENTION = Duration.ofDays(1),
            STALE_EXECUTION = Duration.ofMinutes(2);
    private static final java.time.format.DateTimeFormatter TIME = java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    /** Who is acting: authenticated user (may be null) plus the signed anonymous AI session. */
    public record Actor(UUID userId, String role, String owner, String conversationId) {
        public boolean authenticated() { return userId != null; }
        public boolean guest() { return userId != null && "USER".equals(role); }
        /** Stable pseudonymous reference: no raw user id in MongoDB. */
        public String userRef() {
            if (userId == null) return null;
            try {
                var digest = MessageDigest.getInstance("SHA-256");
                return java.util.HexFormat.of().formatHex(digest.digest(("icastay-ai-user:v1:" + userId).getBytes(StandardCharsets.UTF_8)));
            } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        }
        @Override public String toString() { return "Actor[omitido]"; }
    }

    private final ReservationService reservations;
    private final AiReservationActionStore store;
    private final boolean writesEnabled;
    private final Clock clock;

    @Autowired
    public AiReservationAgent(ReservationService reservations, AiReservationActionStore store,
            @Value("${icastay.ai.reservation-writes-enabled:false}") boolean writesEnabled) {
        this(reservations, store, writesEnabled, Clock.systemUTC());
    }

    public AiReservationAgent(ReservationService reservations, AiReservationActionStore store, boolean writesEnabled, Clock clock) {
        this.reservations = reservations;
        this.store = store;
        this.writesEnabled = writesEnabled;
        this.clock = clock;
    }

    public boolean writesEnabled() { return writesEnabled; }

    // ------------------------------------------------------------------ chat-side (read / prepare) ----------

    /** Access gate shared by every reservation intent. Empty when the actor is a USER. */
    Optional<AiChatResponse> denied(Actor actor) {
        if (!actor.authenticated()) return Optional.of(new AiChatResponse(
                "Para consultar o gestionar tus reservas, inicia sesión con tu cuenta de huésped.",
                AiChatResponse.AGENT_SOURCE, null, null, null, List.of(AiAgentData.Link.login())));
        if (!actor.guest()) return Optional.of(new AiChatResponse(
                "Las reservas desde el asistente están disponibles solo para cuentas de huésped.", AiChatResponse.AGENT_SOURCE));
        return Optional.empty();
    }

    public AiChatResponse listOwn(Actor actor) {
        var gate = denied(actor);
        if (gate.isPresent()) return gate.get();
        var page = reservations.listOwn(actor.userId(), 0);
        if (page.content().isEmpty()) return new AiChatResponse("Aún no tienes reservas registradas.",
                AiChatResponse.AGENT_SOURCE, null, null, null, List.of(AiAgentData.Link.history()));
        var items = page.content().stream().limit(5).map(AiReservationAgent::item).toList();
        var text = new StringBuilder(page.totalElements() > items.size()
                ? "Tus " + items.size() + " reservas más recientes (de " + page.totalElements() + "):"
                : "Tus reservas:");
        for (var item : items) text.append("\n- **").append(item.hotelName()).append("**, habitación ").append(item.roomNumber())
                .append(": ").append(item.checkIn()).append(" → ").append(item.checkOut()).append(", ").append(label(item)).append('.');
        LOG.info("AI_AGENT operation=LIST result=OK count={}", items.size());
        return new AiChatResponse(text.toString(), AiChatResponse.AGENT_SOURCE, null, null, items, List.of(AiAgentData.Link.history()));
    }

    /**
     * Prepares a booking card from a fresh calculate_price result of this turn. The model never supplies the room, the
     * dates or the amount: they come from the verified quote.
     */
    public AiChatResponse prepareBooking(Actor actor, AiToolSession session) {
        var gate = denied(actor);
        if (gate.isPresent()) return gate.get();
        if (!writesEnabled) {
            var links = new ArrayList<AiAgentData.Link>();
            session.selectedHotel().ifPresent(id -> links.add(AiAgentData.Link.hotel(id.toString())));
            return new AiChatResponse("La reserva desde el asistente aún no está habilitada. Puedes reservar desde la página "
                    + "del hotel con las mismas fechas y huéspedes.", AiChatResponse.RESOLVER_SOURCE, null, null, null, links);
        }
        String args = session.quotedRoom().map(room -> "{\"room_id\":\"" + room + "\"}").orElse("{}");
        session.execute("calculate_price", args);
        var quote = session.lastQuote();
        if (quote.isEmpty()) return new AiChatResponse(session.usedCatalog() ? session.verifiedSummary() : session.recoveryMessage(),
                AiChatResponse.RESOLVER_SOURCE, session.catalog().orElse(null));
        var q = quote.get();
        String budgetNote = session.budget() != null && !q.withinBudget()
                ? " Ninguna habitación disponible entra en tu presupuesto; esta es la más económica." : "";
        return bookingCard(actor, session, q, budgetNote);
    }

    /**
     * 04.4.4 «Reservar» on an availability card: same card as {@link #prepareBooking}, for exactly the room the user
     * pressed. Identifiers come from the card but are verified again (ACTIVE hotel, room available in that hotel for these
     * dates and guests, current price). Deterministic: no model call. Nothing is written until the card is confirmed.
     */
    public AiChatResponse prepareFromCard(Actor actor, AiToolSession session, UUID hotelId, UUID roomId, String checkIn,
            String checkOut, int guests) {
        var gate = denied(actor);
        if (gate.isPresent()) return gate.get();
        if (!writesEnabled) return new AiChatResponse("La reserva desde el asistente aún no está habilitada. Puedes reservar desde la "
                + "página del hotel con las mismas fechas y huéspedes.", AiChatResponse.RESOLVER_SOURCE, null, null, null,
                List.of(AiAgentData.Link.hotel(hotelId.toString())));
        boolean active;
        try { active = session.quoteCardRoom(hotelId, roomId, checkIn, checkOut, guests); }
        catch (RuntimeException unavailable) {
            LOG.warn("AI_AGENT operation=PREPARE_FROM_CARD result=UNAVAILABLE");
            return new AiChatResponse("No pude comprobar la habitación en este momento. No se realizó ningún cambio; inténtalo de nuevo.",
                    AiChatResponse.RESOLVER_SOURCE);
        }
        if (!active) {
            LOG.info("AI_AGENT operation=PREPARE_FROM_CARD result=INACTIVE");
            return new AiChatResponse("Ese hotel ya no está disponible en el catálogo. Consulta otros alojamientos.",
                    AiChatResponse.RESOLVER_SOURCE);
        }
        var quote = session.lastQuote().filter(q -> q.roomId().equals(roomId) && q.hotelId().equals(hotelId));
        if (quote.isEmpty()) {
            LOG.info("AI_AGENT operation=PREPARE_FROM_CARD result=STALE");
            var catalog = session.catalog().orElse(null);
            boolean others = catalog != null && catalog.hotels().stream().anyMatch(hotel -> !hotel.rooms().isEmpty());
            return new AiChatResponse("Esa habitación ya no está disponible para esas fechas y huéspedes, o los datos de la tarjeta "
                    + "vencieron. No se preparó ninguna reserva." + (others ? " Estas son las habitaciones disponibles ahora:" : ""),
                    AiChatResponse.RESOLVER_SOURCE, catalog, null, null, List.of(AiAgentData.Link.hotel(hotelId.toString())));
        }
        return bookingCard(actor, session, quote.get(), "");
    }

    private AiChatResponse bookingCard(Actor actor, AiToolSession session, AiToolSession.VerifiedQuote q, String budgetNote) {
        var now = clock.instant();
        var action = new AiReservationAction(UUID.randomUUID().toString(), AiReservationAction.SCHEMA_VERSION, actor.owner(),
                actor.conversationId(), actor.userRef(), AiReservationAction.Type.CREATE, AiReservationAction.Status.PENDING,
                q.hotelId().toString(), q.hotelName(), q.roomId().toString(), q.roomNumber(), q.checkIn().toString(),
                q.checkOut().toString(), q.guests(), q.pricePerNight().toPlainString(), q.total().toPlainString(), q.currency(),
                null, null, now, now.plus(CONFIRMATION_TTL), null, null, now.plus(RETENTION));
        if (!persist(action)) return new AiChatResponse("No pude preparar la confirmación en este momento. Inténtalo de nuevo en un momento.",
                AiChatResponse.RESOLVER_SOURCE);
        session.applyPendingAction(action.id(), actor.userRef());
        session.ask(List.of("confirmation"));
        LOG.info("AI_AGENT operation=PREPARE_CREATE result=OK");
        return new AiChatResponse("Revisa los datos y pulsa **Confirmar reserva** para crearla." + budgetNote
                + " Quedará pendiente de pago durante 15 minutos. Esta confirmación vence a las "
                + TIME.format(action.expiresAt().atZone(pe.edu.utp.icastay.reservation.ReservationLimits.BUSINESS_ZONE)) + " (hora de Perú).",
                AiChatResponse.AGENT_SOURCE, null, AiAgentData.ActionCard.of(action), null, null);
    }

    /** Prepares a cancellation card. Only unpaid (PENDING_PAYMENT, hold active) reservations qualify. */
    public AiChatResponse prepareCancel(Actor actor, AiToolSession session, String normalizedHint, Integer choice) {
        var gate = denied(actor);
        if (gate.isPresent()) return gate.get();
        if (!writesEnabled) return new AiChatResponse("La cancelación desde el asistente aún no está habilitada. Puedes revisar tus "
                + "reservas en Mis reservas.", AiChatResponse.RESOLVER_SOURCE, null, null, null, List.of(AiAgentData.Link.history()));
        var all = reservations.listOwn(actor.userId(), 0).content();
        var cancellable = all.stream().filter(item -> "PENDING_PAYMENT".equals(item.status()) && !item.holdExpired()).toList();
        boolean paid = all.stream().anyMatch(item -> "CONFIRMED".equals(item.status()));
        if (cancellable.isEmpty()) return new AiChatResponse("No tienes reservas pendientes de pago que se puedan cancelar."
                + (paid ? " Las reservas pagadas no se cancelan desde el asistente: no hay una política de reembolso publicada." : ""),
                AiChatResponse.AGENT_SOURCE, null, null, null, List.of(AiAgentData.Link.history()));
        List<UserReservationView> candidates = cancellable;
        var offered = session.awaiting().contains("reservation") ? session.options() : List.<AiConversationContext.Option>of();
        if (choice != null && choice >= 1 && choice <= offered.size()) {
            UUID wanted = offered.get(choice - 1).id();
            candidates = cancellable.stream().filter(item -> item.id().equals(wanted)).toList();
        } else if (normalizedHint != null && !normalizedHint.isBlank()) {
            var named = cancellable.stream().filter(item -> normalizedHint.contains(normalize(item.hotelName()))
                    || normalizedHint.contains("habitacion " + normalize(item.roomNumber()))).toList();
            if (!named.isEmpty()) candidates = named;
        }
        if (candidates.size() > 1) {
            var options = candidates.stream().limit(5).map(item -> new AiConversationContext.Option(item.id(),
                    item.hotelName() + " · " + item.checkIn() + " → " + item.checkOut(), null)).toList();
            session.offerOptions(options);
            session.ask(List.of("reservation"));
            var text = new StringBuilder("Tienes varias reservas pendientes de pago. ¿Cuál quieres cancelar? Responde con el número:");
            for (int i = 0; i < options.size(); i++) text.append("\n").append(i + 1).append(". ").append(options.get(i).name());
            return new AiChatResponse(text.toString(), AiChatResponse.AGENT_SOURCE, null, null,
                    candidates.stream().limit(5).map(AiReservationAgent::item).toList(), null);
        }
        if (candidates.isEmpty()) return new AiChatResponse("Esa reserva ya no está pendiente de pago.", AiChatResponse.AGENT_SOURCE);
        var target = candidates.getFirst();
        var now = clock.instant();
        var action = new AiReservationAction(UUID.randomUUID().toString(), AiReservationAction.SCHEMA_VERSION, actor.owner(),
                actor.conversationId(), actor.userRef(), AiReservationAction.Type.CANCEL, AiReservationAction.Status.PENDING,
                target.hotelId().toString(), target.hotelName(), target.roomId().toString(), target.roomNumber(),
                target.checkIn().toString(), target.checkOut().toString(), target.guests(),
                target.nightlyPriceSnapshot().toPlainString(), target.totalAmount().toPlainString(), target.currency(),
                target.id().toString(), null, now, now.plus(CONFIRMATION_TTL), null, null, now.plus(RETENTION));
        if (!persist(action)) return new AiChatResponse("No pude preparar la confirmación en este momento. Inténtalo de nuevo en un momento.",
                AiChatResponse.RESOLVER_SOURCE);
        session.applyPendingAction(action.id(), actor.userRef());
        session.ask(List.of("confirmation"));
        LOG.info("AI_AGENT operation=PREPARE_CANCEL result=OK");
        return new AiChatResponse("Revisa la reserva y pulsa **Cancelar reserva** para confirmar la cancelación. Se liberará la habitación.",
                AiChatResponse.AGENT_SOURCE, null, AiAgentData.ActionCard.of(action), null, null);
    }

    /** Text reply to «sí»/«confirmo»: writes only happen through the card button, so point to it. */
    public Optional<AiChatResponse> pendingReminder(Actor actor, AiToolSession session) {
        if (session.pendingAction() == null || !actor.guest() || !actor.userRef().equals(session.userRef())) return Optional.empty();
        Optional<AiReservationAction> action;
        try { action = store.find(session.pendingAction(), actor.owner(), actor.conversationId(), actor.userRef()); }
        catch (RuntimeException unavailable) { return Optional.empty(); }
        return action.filter(item -> item.status() == AiReservationAction.Status.PENDING && item.expiresAt().isAfter(clock.instant()))
                .map(item -> new AiChatResponse("Para continuar, pulsa el botón **" + (item.type() == AiReservationAction.Type.CREATE
                        ? "Confirmar reserva" : "Cancelar reserva") + "** de la tarjeta. Por seguridad no ejecuto cambios con un mensaje de texto.",
                        AiChatResponse.AGENT_SOURCE, null, AiAgentData.ActionCard.of(item), null, null));
    }

    /** «no» to a pending card: the proposal is discarded. */
    public Optional<AiChatResponse> discard(Actor actor, AiToolSession session) {
        if (session.pendingAction() == null || !actor.guest() || !actor.userRef().equals(session.userRef())) return Optional.empty();
        try { store.supersede(actor.owner(), actor.conversationId(), actor.userRef(), ""); }
        catch (RuntimeException unavailable) { LOG.warn("AI_AGENT operation=DISCARD result=UNAVAILABLE"); }
        session.applyPendingAction(null, actor.userRef());
        session.ask(List.of());
        return Optional.of(new AiChatResponse("De acuerdo, descarté la propuesta. No se realizó ningún cambio.", AiChatResponse.RESOLVER_SOURCE));
    }

    private boolean persist(AiReservationAction action) {
        try {
            store.insert(action);
            store.supersede(action.ownerReference(), action.conversationId(), action.userId(), action.id());
            return true;
        } catch (RuntimeException unavailable) {
            LOG.warn("AI_AGENT operation=PREPARE result=UNAVAILABLE");
            return false;
        }
    }

    // ------------------------------------------------------------------ confirmation (the only write path) ----

    public AiAgentData.ConfirmResult confirm(String id, Actor actor) {
        if (!writesEnabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!actor.guest()) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        try { if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException(); }
        catch (IllegalArgumentException invalid) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
        var now = clock.instant();
        var claimed = store.claim(id, actor.owner(), actor.conversationId(), actor.userRef(), now);
        if (claimed.isEmpty()) {
            var existing = store.find(id, actor.owner(), actor.conversationId(), actor.userRef())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            switch (existing.status()) {
                case DONE -> { return done(existing, existing.reservationId(), actor); }
                case STALE -> { return result(AiAgentData.Outcome.STALE, "Esta propuesta ya no es válida: fue reemplazada o cambió. Usa la tarjeta más reciente.", existing); }
                case FAILED -> { return result(AiAgentData.Outcome.REJECTED, rejection(existing.outcome()), existing); }
                case PENDING -> {
                    // Released after an ambiguous failure: PostgreSQL may still have committed it.
                    var recovered = recoverCommitted(existing, actor);
                    if (recovered.isPresent()) return recovered.get();
                    return result(AiAgentData.Outcome.EXPIRED, "La confirmación venció. Pide de nuevo la reserva para ver datos actualizados.", existing);
                }
                case EXECUTING -> {
                    // A previous execution may have committed in PostgreSQL and stopped before updating MongoDB.
                    var recovered = recoverCommitted(existing, actor);
                    if (recovered.isPresent()) return recovered.get();
                    claimed = store.reclaim(id, actor.owner(), actor.conversationId(), actor.userRef(), now.minus(STALE_EXECUTION), now);
                    if (claimed.isEmpty()) return result(AiAgentData.Outcome.IN_PROGRESS, "La operación se está procesando. Revisa Mis reservas en unos segundos.", existing);
                    LOG.info("AI_AGENT operation=CONFIRM result=RECLAIMED");
                }
            }
        }
        return execute(claimed.get(), actor);
    }

    private AiAgentData.ConfirmResult execute(AiReservationAction action, Actor actor) {
        // Idempotency key shared with PostgreSQL (ai_reservation_operations, same transaction as the write): a repeated,
        // reclaimed or concurrent execution returns what the first one committed instead of writing again.
        var key = UUID.fromString(action.id());
        try {
            if (action.type() == AiReservationAction.Type.CANCEL) {
                reservations.cancelOwnPending(actor.userId(), UUID.fromString(action.reservationId()), key);
                finish(action, AiReservationAction.Status.DONE, action.reservationId(), "CANCELLED");
                LOG.info("AI_AGENT operation=CANCEL result=DONE");
                return done(action, action.reservationId(), actor);
            }
            var created = reservations.createQuoted(actor.userId(), new CreateReservationRequest(UUID.fromString(action.roomId()),
                    LocalDate.parse(action.checkIn()), LocalDate.parse(action.checkOut()), action.guests()),
                    new BigDecimal(action.total()), action.currency(), key);
            finish(action, AiReservationAction.Status.DONE, created.id().toString(), "CREATED");
            LOG.info("AI_AGENT operation=CREATE result=DONE");
            return done(action, created.id().toString(), actor);
        } catch (ReservationService.QuoteChangedException changed) {
            finish(action, AiReservationAction.Status.STALE, null, "PRICE_CHANGED");
            LOG.info("AI_AGENT operation=CONFIRM result=PRICE_CHANGED");
            return result(AiAgentData.Outcome.PRICE_CHANGED, "El precio cambió desde que preparé la tarjeta. No se creó la reserva: "
                    + "pide de nuevo la reserva en el chat para ver el precio actualizado y confirmarlo.", action);
        } catch (ResponseStatusException rejected) {
            int status = rejected.getStatusCode().value();
            if (status == 409 && action.type() == AiReservationAction.Type.CREATE) {
                finish(action, AiReservationAction.Status.STALE, null, "UNAVAILABLE");
                LOG.info("AI_AGENT operation=CONFIRM result=UNAVAILABLE");
                return new AiAgentData.ConfirmResult(AiAgentData.Outcome.UNAVAILABLE, "La habitación ya no está disponible para esas fechas. "
                        + "No se creó la reserva; consulta otras fechas u hoteles.", null, null, null, List.of(AiAgentData.Link.hotel(action.hotelId())));
            }
            if (status >= 400 && status < 500) {
                String reason = status == 409 ? "NOT_PENDING" : status == 404 ? "NOT_FOUND" : "INVALID";
                finish(action, AiReservationAction.Status.FAILED, null, reason);
                LOG.info("AI_AGENT operation=CONFIRM result=REJECTED reason={}", reason);
                return result(AiAgentData.Outcome.REJECTED, rejection(reason), action);
            }
            return retry(action);
        } catch (RuntimeException failure) {
            return retry(action);
        }
    }

    /**
     * Committed operation of this action in PostgreSQL, looked up only by its persistent key (no timestamps, rooms or
     * dates, so clock skew between servers is irrelevant). Empty when not applied or PostgreSQL is unavailable.
     */
    private Optional<String> committed(AiReservationAction action, UUID guestUserId) {
        try {
            return reservations.findAiOperation(UUID.fromString(action.id()))
                    .filter(op -> guestUserId == null || op.guestUserId().equals(guestUserId))
                    .filter(op -> op.operation().equals(action.type().name()))
                    .map(op -> op.reservationId().toString());
        } catch (RuntimeException unavailable) {
            LOG.warn("AI_AGENT operation=RECOVER result=UNAVAILABLE");
            return Optional.empty();
        }
    }

    private Optional<AiAgentData.ConfirmResult> recoverCommitted(AiReservationAction action, Actor actor) {
        var reservationId = committed(action, actor.userId());
        if (reservationId.isEmpty()) return Optional.empty();
        try { store.recover(action.id(), reservationId.get(), clock.instant()); }
        catch (RuntimeException unavailable) { LOG.warn("AI_AGENT operation=RECOVER result=STORE_UNAVAILABLE"); }
        LOG.info("AI_AGENT operation=CONFIRM result=RECOVERED");
        return Optional.of(done(action, reservationId.get(), actor));
    }

    /**
     * Recovery sweep after restarts (04.4.3): EXECUTING actions idle for longer than STALE_EXECUTION become DONE when
     * PostgreSQL has their key, or PENDING otherwise (nothing was committed; the card can be confirmed again while it
     * is valid). Never writes to PostgreSQL. Returns how many actions changed.
     */
    public int recoverStale() {
        if (!writesEnabled) return 0;
        var now = clock.instant();
        var staleBefore = now.minus(STALE_EXECUTION);
        int changed = 0;
        try {
            for (var action : store.staleExecuting(staleBefore, 50)) {
                List<String> applied;
                try {
                    applied = reservations.findAiOperation(UUID.fromString(action.id()))
                            .filter(op -> op.operation().equals(action.type().name()))
                            .map(op -> List.of(op.reservationId().toString())).orElse(List.of());
                } catch (RuntimeException unavailable) { continue; } // Unknown: never release without an answer.
                if (!applied.isEmpty()) { store.recover(action.id(), applied.getFirst(), now); changed++; }
                else if (store.releaseStale(action.id(), staleBefore)) changed++;
            }
        } catch (RuntimeException unavailable) {
            LOG.warn("AI_AGENT operation=RECOVERY_SWEEP result=UNAVAILABLE");
        }
        if (changed > 0) LOG.info("AI_AGENT operation=RECOVERY_SWEEP result=OK changed={}", changed);
        return changed;
    }

    private void finish(AiReservationAction action, AiReservationAction.Status status, String reservationId, String outcome) {
        try { store.finish(action.id(), status, reservationId, outcome, clock.instant()); }
        catch (RuntimeException unavailable) {
            // The database already decided; a later confirmation reconciles from PostgreSQL (see alreadyApplied).
            LOG.warn("AI_AGENT operation=FINISH result=UNAVAILABLE");
        }
    }

    private AiAgentData.ConfirmResult retry(AiReservationAction action) {
        try { store.release(action.id()); } catch (RuntimeException ignored) { LOG.warn("AI_AGENT operation=RELEASE result=UNAVAILABLE"); }
        LOG.warn("AI_AGENT operation=CONFIRM result=RETRY");
        return new AiAgentData.ConfirmResult(AiAgentData.Outcome.RETRY, "No pude completar la operación ahora. No se realizó ningún cambio; "
                + "puedes reintentar con la misma tarjeta.", null, null, AiAgentData.ActionCard.of(action), List.of());
    }

    private AiAgentData.ConfirmResult done(AiReservationAction action, String reservationId, Actor actor) {
        if (action.type() == AiReservationAction.Type.CANCEL) return new AiAgentData.ConfirmResult(AiAgentData.Outcome.DONE,
                "Reserva cancelada. La habitación quedó liberada.", reservationId, null, null,
                List.of(AiAgentData.Link.detail(reservationId), AiAgentData.Link.history()));
        Instant deadline = null;
        try { deadline = reservations.findOwn(actor.userId(), UUID.fromString(reservationId)).expiresAt(); } catch (RuntimeException ignored) { /* link still works */ }
        return new AiAgentData.ConfirmResult(AiAgentData.Outcome.DONE, "Reserva creada y pendiente de pago. Tienes 15 minutos para pagar; "
                + "después la habitación se libera.", reservationId, deadline, null,
                List.of(AiAgentData.Link.payment(reservationId), AiAgentData.Link.history()));
    }

    private static AiAgentData.ConfirmResult result(AiAgentData.Outcome outcome, String message, AiReservationAction action) {
        var links = action.reservationId() != null && action.type() == AiReservationAction.Type.CANCEL
                ? List.of(AiAgentData.Link.detail(action.reservationId()), AiAgentData.Link.history()) : List.of(AiAgentData.Link.history());
        return new AiAgentData.ConfirmResult(outcome, message, null, null, null, links);
    }

    private static String rejection(String reason) {
        return switch (reason == null ? "" : reason) {
            case "NOT_PENDING" -> "La reserva ya no está pendiente de pago (pagada, cancelada o vencida). No se realizó ningún cambio.";
            case "NOT_FOUND" -> "La reserva, la habitación o el hotel ya no están activos. No se realizó ningún cambio.";
            default -> "Los datos ya no son válidos (por ejemplo, la fecha de entrada ya pasó). No se realizó ningún cambio.";
        };
    }

    private static AiAgentData.Reservation item(UserReservationView view) {
        return new AiAgentData.Reservation(view.id().toString(), view.hotelName(), view.roomNumber(), view.checkIn().toString(),
                view.checkOut().toString(), view.guests(), view.status(), view.totalAmount().toPlainString(), view.currency(),
                view.expiresAt(), view.holdExpired());
    }

    private static String label(AiAgentData.Reservation item) {
        return switch (item.status()) {
            case "PENDING_PAYMENT" -> item.holdExpired() ? "plazo de pago vencido" : "pendiente de pago";
            case "CONFIRMED" -> "pagada";
            case "CANCELLED" -> "cancelada";
            default -> "vencida";
        };
    }

    static String normalize(String value) {
        return java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
    }
}
