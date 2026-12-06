package pe.edu.utp.icastay.ai.agent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import pe.edu.utp.icastay.ai.AiChatResponse;
import pe.edu.utp.icastay.ai.tools.AiCatalogTools;
import pe.edu.utp.icastay.ai.tools.AiConversationContext;
import pe.edu.utp.icastay.ai.tools.AiToolSession;
import pe.edu.utp.icastay.reservation.ReservationLimits;

/**
 * Deterministic turns resolved by Spring without calling the model: short replies that only carry criteria («4»,
 * «mañana por dos noches», «presupuesto 200», «sí»), simple catalog requests («hoteles», «precio total») and every
 * reservation intent. A message qualifies only when every word is recognized; anything else goes to the model.
 * Catalog data comes from the same validated tools the model uses, and reservation intents never reach the model, so
 * personal reservation data is never sent to the provider.
 */
@Component
public class AiTurnResolver {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AiTurnResolver.class);
    private static final String NUM = "(\\d{1,3}|un|uno|una|dos|tres|cuatro|cinco|seis|siete|ocho|nueve|diez)";
    private static final Map<String, Integer> WORDS = Map.ofEntries(Map.entry("un", 1), Map.entry("uno", 1), Map.entry("una", 1),
            Map.entry("dos", 2), Map.entry("tres", 3), Map.entry("cuatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6),
            Map.entry("siete", 7), Map.entry("ocho", 8), Map.entry("nueve", 9), Map.entry("diez", 10),
            Map.entry("primero", 1), Map.entry("primera", 1), Map.entry("segundo", 2), Map.entry("segunda", 2),
            Map.entry("tercero", 3), Map.entry("tercera", 3), Map.entry("cuarto", 4), Map.entry("cuarta", 4),
            Map.entry("quinto", 5), Map.entry("quinta", 5));
    private static final Map<String, Integer> MONTHS = Map.ofEntries(Map.entry("enero", 1), Map.entry("febrero", 2),
            Map.entry("marzo", 3), Map.entry("abril", 4), Map.entry("mayo", 5), Map.entry("junio", 6), Map.entry("julio", 7),
            Map.entry("agosto", 8), Map.entry("septiembre", 9), Map.entry("setiembre", 9), Map.entry("octubre", 10),
            Map.entry("noviembre", 11), Map.entry("diciembre", 12));
    private static final String MONTH = "(enero|febrero|marzo|abril|mayo|junio|julio|agosto|septiembre|setiembre|octubre|noviembre|diciembre)";

    private static final Pattern LIST_MINE = Pattern.compile("\\b(?:ver |mostrar |consultar |revisar )?(?:mis|mi) reservas?\\b|\\breservas? (?:que tengo|hechas|activas)\\b");
    private static final Pattern CANCEL = Pattern.compile("\\b(?:cancela|cancelar|cancelame|anula|anular)\\b(?: (?:la|mi|mis|una|esa|esta))? ?(?:reservas?)?\\b");
    private static final Pattern BOOK = Pattern.compile("\\b(?:quiero |quisiera |deseo |me gustaria )?(?:hacer (?:la |una )?reserva|reservar(?:la|lo)?|reservala|reservalo|reservame|reservemos|reserva)\\b");
    private static final Pattern PRICE = Pattern.compile("\\b(?:precio total|precio final|costo total|total de la estancia|cuanto (?:me |nos )?(?:costaria|cuesta|sale|saldria|seria|es)(?: (?:en total|todo|la estancia|toda la estancia))?|precio|total)\\b");
    private static final Pattern AVAILABILITY = Pattern.compile("\\b(?:disponibilidad|disponibles?|hay cupo|hay habitaciones)\\b");
    private static final Pattern HOTELS = Pattern.compile("\\b(?:hoteles|hotel|alojamientos?|hospedajes?|hostales?|habitacion(?:es)?|cuartos?)\\b");
    private static final Pattern GUESTS = Pattern.compile("\\b(?:para |somos |seremos )?" + NUM + " (?:personas?|huespedes?|adultos?|pax|viajeros?)\\b"
            + "|\\b(?:somos|seremos|vamos) " + NUM + "\\b");
    /** One guest in natural language: «para mí», «solo yo», «viajo sola», «una sola persona». Not «para mi pareja». */
    private static final Pattern SOLO = Pattern.compile("\\b(?:para mi sol[oa]|para mi(?=\\s*$|\\s+(?:en|desde|del?|por|manana|hoy|pasado|hasta|\\d))"
            + "|solo yo|yo sol[oa]|viajo sol[oa]|(?:una|1) sola persona)\\b");
    private static final Pattern NIGHTS = Pattern.compile("\\b(?:por |durante |de )?" + NUM + " noches?\\b");
    private static final Pattern BUDGET = Pattern.compile(
            "\\b(?:mi )?(?:presupuesto(?: maximo)?(?: es)?(?: de)?|hasta|maximo|max|no mas de|menos de)\\s*(?:s/\\s*)?(\\d{2,6}(?:[.,]\\d{1,2})?)(?:\\s*(?:soles|pen))?(?:\\s*(?:por|la|cada)\\s*noche)?"
            + "|(?:s/\\s*)(\\d{2,6}(?:[.,]\\d{1,2})?)(?:\\s*(?:por|la|cada)\\s*noche)?"
            + "|\\b(\\d{2,6}(?:[.,]\\d{1,2})?)\\s*(?:soles|pen)\\b(?:\\s*(?:por|la|cada)\\s*noche)?");
    private static final Pattern ISO = Pattern.compile("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b");
    private static final Pattern RANGE = Pattern.compile("\\b(?:del |desde el )?(\\d{1,2}) (?:al|hasta el|a) (\\d{1,2}) de " + MONTH + "(?: (?:de |del )?(\\d{4}))?");
    private static final Pattern DAY_MONTH = Pattern.compile("\\b(?:el )?(\\d{1,2}) de " + MONTH + "(?: (?:de |del )?(\\d{4}))?");
    private static final Pattern SLASH = Pattern.compile("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b");
    private static final Pattern RELATIVE = Pattern.compile("\\b(pasado manana|manana|hoy)\\b");
    private static final Pattern CITY = Pattern.compile("\\ben ((?:[a-z]+)(?: [a-z]+){0,2})");
    private static final Pattern CHOICE = Pattern.compile("^(?:el |la |opcion |numero |hotel |reserva )?(\\d{1,3}|primero|primera|segundo|segunda|tercero|tercera|cuarto|cuarta|quinto|quinta)$");
    private static final Pattern NUMBER = Pattern.compile("^(\\d{1,6}(?:[.,]\\d{1,2})?)$");
    private static final Set<String> CONFIRM = Set.of("si", "confirmo", "confirmar", "ok", "dale", "de acuerdo", "claro", "correcto",
            "perfecto", "adelante", "si confirmo", "si por favor", "hazlo", "si hazlo", "confirmado", "si reserva", "si dale");
    private static final Set<String> DECLINE = Set.of("no", "mejor no", "no gracias", "descarta", "descartar", "olvidalo", "no quiero");
    private static final Set<String> CITY_STOP = Set.of("para", "con", "del", "desde", "por", "y", "de", "el", "la", "los", "las",
            "que", "hoy", "manana", "pasado", "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
            "setiembre", "octubre", "noviembre", "diciembre", "total", "noche", "noches", "este", "esta", "ese", "esa", "mi");
    private static final Set<String> FILLER = Set.of("a", "al", "el", "la", "los", "las", "lo", "de", "del", "en", "para", "por", "con",
            "y", "e", "o", "u", "un", "una", "unos", "unas", "que", "quiero", "quisiera", "queremos", "me", "mi", "nos", "te", "es",
            "son", "seria", "hay", "ver", "muestrame", "muestra", "mostrar", "dame", "danos", "lista", "listar", "busca", "buscar",
            "buscame", "consulta", "consultar", "revisa", "dime", "puedes", "podrias", "porfa", "favor", "gracias", "bien", "vale",
            "entonces", "ahora", "tambien", "solo", "todo", "toda", "estancia", "noche", "noches", "viajar", "viaje", "viajo",
            "viajamos", "ir", "llegar", "llegada", "llego", "llegamos", "salir", "salida", "salgo", "entrada", "quedarme", "quedarnos",
            "hospedarme", "hospedarnos", "alojarme", "estar", "cuales", "opciones", "disponibles", "habitacion", "habitaciones",
            "soles", "pen", "hola", "ok", "si", "check", "in", "out", "fechas", "fecha", "desde", "hasta", "cuanto", "sera",
            "registrados", "registrado", "activos", "tienen", "tienes", "ofrecen", "entrar", "huespedes", "personas",
            "busco", "buscamos", "necesito", "necesitamos", "requiero", "deseo");

    private final java.util.function.Supplier<AiReservationAgent> agents;

    @Autowired
    public AiTurnResolver(ObjectProvider<AiReservationAgent> agents) { this.agents = agents::getIfAvailable; }

    /** Explicit agent (may be null: catalog-only resolution). */
    public AiTurnResolver(AiReservationAgent agent) { this.agents = () -> agent; }

    private record Parsed(String text, boolean listMine, boolean cancel, boolean book, boolean price, boolean availability,
            boolean hotels, boolean confirm, boolean decline, Integer guests, Integer nights, BigDecimal budget,
            List<LocalDate> dates, String city, Integer choice, UUID named, String bareNumber, boolean simple) {
        boolean anyCriteria() { return guests != null || nights != null || budget != null || !dates.isEmpty() || city != null; }
    }

    /** Empty when the turn is not simple: the caller then uses the model. */
    public Optional<AiChatResponse> resolve(String message, AiToolSession session, AiReservationAgent.Actor actor) {
        var parsed = parse(message, session);
        if (!parsed.simple()) return Optional.empty();
        var result = decide(parsed, session, actor);
        result.ifPresent(answer -> LOG.info("AI_RESOLVER result=RESOLVED intent={}", session.intent() == null ? "NONE" : session.intent()));
        return result;
    }

    private Optional<AiChatResponse> decide(Parsed p, AiToolSession session, AiReservationAgent.Actor actor) {
        var agent = agents.get();
        boolean mine = actor != null && actor.userRef() != null && actor.userRef().equals(session.userRef());
        if (!mine && session.pendingAction() != null) session.applyPendingAction(null, null); // another user: drop its state
        if (agent != null && actor != null) {
            if (p.listMine() && !p.cancel()) return Optional.of(agent.listOwn(actor));
            if (p.cancel()) { session.applyIntent("CANCEL"); return Optional.of(agent.prepareCancel(actor, session, p.text(), p.choice())); }
            if (session.awaiting().contains("reservation") && p.choice() != null)
                return Optional.of(agent.prepareCancel(actor, session, null, p.choice()));
            if (p.confirm()) return Optional.of(agent.pendingReminder(actor, session).orElseGet(() ->
                    new AiChatResponse("No hay ninguna acción pendiente de confirmar. ¿Qué te gustaría hacer?", AiChatResponse.RESOLVER_SOURCE)));
            if (p.decline()) { var discarded = agent.discard(actor, session); if (discarded.isPresent()) return discarded; }
        }
        if (p.confirm() || p.decline()) return Optional.empty();

        // Criteria from this message. A bare number fills what the previous answer asked for.
        var notes = new ArrayList<String>();
        Integer guests = p.guests(), choice = p.choice();
        BigDecimal budget = p.budget();
        if (p.bareNumber() != null) {
            var awaiting = session.awaiting();
            if (awaiting.contains("hotel") && choice != null) { /* handled below */ }
            else if (awaiting.contains("guests") && choice != null) { guests = choice; choice = null; }
            else if (awaiting.contains("budget")) budget = amount(p.bareNumber());
            else return Optional.empty(); // «4» without a question to answer: let the model interpret it.
        }
        if (guests != null) {
            if (guests < 1 || guests > ReservationLimits.MAX_GUESTS) {
                session.ask(List.of("guests"));
                return Optional.of(text("Cada reserva admite de 1 a " + ReservationLimits.MAX_GUESTS + " huéspedes por habitación. "
                        + "¿Cuántos huéspedes serán por habitación?"));
            }
            session.applyGuests(guests);
            notes.add(guests + (guests == 1 ? " huésped" : " huéspedes"));
        }
        if (budget != null) {
            if (budget.signum() <= 0 || budget.compareTo(new BigDecimal("100000")) > 0) return Optional.empty();
            session.applyBudget(budget);
            notes.add("presupuesto hasta " + budget.stripTrailingZeros().toPlainString() + " por noche");
        }
        if (p.city() != null) session.applyCity(p.city());
        var dateIssue = applyDates(p, session, notes);
        if (dateIssue != null) { session.ask(List.of("dates")); return Optional.of(text(dateIssue)); }
        if (p.named() != null) session.selectHotel(p.named());
        else if (choice != null) {
            var options = session.awaiting().contains("hotel") ? session.availableOptions() : session.options();
            if (choice < 1 || choice > options.size()) {
                if (!session.awaiting().contains("hotel")) return Optional.empty();
                session.ask(List.of("hotel"));
                return Optional.of(text("Elige un número entre 1 y " + options.size() + "."));
            }
            session.selectHotel(options.get(choice - 1).id());
        }

        boolean search = p.hotels() && p.named() == null && p.choice() == null;
        String intent = p.book() ? "BOOK" : p.price() ? "PRICE" : p.availability() ? "AVAILABILITY" : search ? "SEARCH" : null;
        if (intent == null) {
            if (!p.anyCriteria() && guests == null && budget == null && p.named() == null && choice == null) return Optional.empty();
            intent = session.intent();
            if (intent == null && !session.hasCatalogCriteria() && session.options().isEmpty()) return Optional.empty();
            if (intent == null || "SEARCH".equals(intent) || "CANCEL".equals(intent)) intent = "AVAILABILITY";
        }
        session.applyIntent(intent);
        String ack = notes.isEmpty() ? "" : "Anoté " + String.join(", ", notes) + ". ";

        if ("BOOK".equals(intent) && agent != null && actor != null) {
            var gate = agent.denied(actor);
            if (gate.isPresent()) return gate;
            if (!agent.writesEnabled()) return Optional.of(agent.prepareBooking(actor, session)); // explains, no card
        }
        if ("SEARCH".equals(intent) && !(p.anyCriteria() && session.pendingFields().isEmpty())) {
            session.execute("search_hotels", p.city() == null ? "{}" : "{\"city\":" + json(p.city()) + "}");
            return Optional.of(catalog(session));
        }
        if (!session.pendingFields().isEmpty()) {
            session.ask(session.pendingFields());
            return Optional.of(text(ack + "Para " + ("BOOK".equals(intent) ? "preparar la reserva" : "PRICE".equals(intent)
                    ? "calcular el precio total" : "comprobar disponibilidad") + " indica: " + labels(session.pendingFields()) + "."));
        }
        if ("AVAILABILITY".equals(intent)) {
            session.execute("check_availability", "{}");
            return Optional.of(catalog(session));
        }
        // PRICE and BOOK need one hotel.
        if (session.selectedHotel().isEmpty()) {
            if (session.availableOptions().isEmpty() || !session.awaiting().contains("hotel")) session.execute("check_availability", "{}");
            if (session.selectedHotel().isEmpty()) {
                var options = session.availableOptions();
                if (options.isEmpty()) return Optional.of(catalog(session));
                if (options.size() == 1) session.selectHotel(options.getFirst().id());
                else if ("PRICE".equals(intent)) {
                    // QA: the total of every available option instead of asking first; the user then picks one.
                    for (var option : options) session.execute("calculate_price", "{\"hotel_id\":\"" + option.id() + "\"}");
                    session.clearSelection();
                    session.ask(List.of("hotel"));
                    return Optional.of(catalog(session));
                } else {
                    session.ask(List.of("hotel"));
                    var question = new StringBuilder(ack + "¿Para qué hotel? Responde con el número o el nombre:");
                    for (int i = 0; i < options.size(); i++) question.append("\n").append(i + 1).append(". ").append(options.get(i).name());
                    return Optional.of(new AiChatResponse(question.toString(), AiChatResponse.RESOLVER_SOURCE, session.catalog().orElse(null)));
                }
            }
        }
        if ("BOOK".equals(intent) && agent != null && actor != null) return Optional.of(agent.prepareBooking(actor, session));
        session.execute("calculate_price", session.quotedRoom().map(room -> "{\"room_id\":\"" + room + "\"}").orElse("{}"));
        return Optional.of(catalog(session));
    }

    private static AiChatResponse catalog(AiToolSession session) {
        if (!session.usedCatalog()) return new AiChatResponse(session.recoveryMessage(), AiChatResponse.RESOLVER_SOURCE);
        return new AiChatResponse(session.verifiedSummary(), AiCatalogTools.SOURCE, session.catalog().orElse(null));
    }

    private static AiChatResponse text(String answer) { return new AiChatResponse(answer, AiChatResponse.RESOLVER_SOURCE); }

    private static String labels(List<String> fields) {
        var labels = new ArrayList<String>();
        if (fields.contains("dates")) labels.add("fechas de entrada y salida (o entrada y número de noches)");
        if (fields.contains("guests")) labels.add("número de huéspedes por habitación");
        return String.join(" y ", labels);
    }

    /** Applies dates; returns a user-facing problem or null. */
    private static String applyDates(Parsed p, AiToolSession session, List<String> notes) {
        if (p.dates().isEmpty() && p.nights() == null) return null;
        LocalDate today = session.today();
        LocalDate in = p.dates().isEmpty() ? session.checkIn().orElse(null) : p.dates().getFirst();
        LocalDate out = p.dates().size() > 1 ? p.dates().get(1) : null;
        if (in != null && p.nights() != null) out = in.plusDays(p.nights());
        if (in == null) return "¿Desde qué fecha? Indica la fecha de entrada; ya anoté " + p.nights() + " noches.";
        if (out == null) out = p.dates().isEmpty() ? session.checkOut().orElse(null) : null;
        if (in.isBefore(today)) return "La fecha de entrada no puede ser anterior a hoy (" + today + ", hora de Perú). ¿Qué fechas prefieres?";
        if (out == null) {
            session.applyStay(in, null);
            return "Anoté la entrada el " + in + ". ¿Cuántas noches te quedarás o cuál es la fecha de salida?";
        }
        if (!out.isAfter(in)) return "La salida debe ser posterior a la entrada. ¿Qué fechas prefieres?";
        if (ChronoUnit.DAYS.between(in, out) > 30) return "Puedo consultar estancias de hasta 30 noches. ¿Qué fechas prefieres?";
        session.applyStay(in, out);
        notes.add("entrada " + in + " y salida " + out + " (" + ChronoUnit.DAYS.between(in, out) + " noches)");
        return null;
    }

    // ------------------------------------------------------------------ parsing ---------------------------------

    private Parsed parse(String message, AiToolSession session) {
        String n = normalize(message);
        if (n.isEmpty() || n.length() > 160) return notSimple(n);
        var consumed = new StringBuilder(n);
        boolean listMine = consume(LIST_MINE, n, consumed), cancel = consume(CANCEL, n, consumed);
        boolean book = !cancel && !listMine && consume(BOOK, n, consumed);
        boolean price = consume(PRICE, n, consumed), availability = consume(AVAILABILITY, n, consumed);
        boolean confirm = CONFIRM.contains(n), decline = DECLINE.contains(n);
        if (confirm || decline) blank(consumed, 0, n.length());

        var dates = dates(consumed, session.today());
        Integer nights = null;
        Matcher nightsMatch = NIGHTS.matcher(consumed.toString());
        if (nightsMatch.find()) { nights = number(nightsMatch.group(1)); blank(consumed, nightsMatch.start(), nightsMatch.end()); }
        Integer guests = null;
        Matcher guestsMatch = GUESTS.matcher(consumed.toString());
        Matcher soloMatch = SOLO.matcher(consumed.toString());
        if (guestsMatch.find()) {
            guests = number(guestsMatch.group(1) != null ? guestsMatch.group(1) : guestsMatch.group(2));
            blank(consumed, guestsMatch.start(), guestsMatch.end());
        } else if (soloMatch.find()) {
            guests = 1;
            blank(consumed, soloMatch.start(), soloMatch.end());
        }
        BigDecimal budget = null;
        Matcher budgetMatch = BUDGET.matcher(consumed.toString());
        if (budgetMatch.find()) {
            String raw = budgetMatch.group(1) != null ? budgetMatch.group(1) : budgetMatch.group(2) != null ? budgetMatch.group(2) : budgetMatch.group(3);
            budget = amount(raw);
            blank(consumed, budgetMatch.start(), budgetMatch.end());
        }
        boolean hotels = consume(HOTELS, n, consumed);

        String city = null;
        if (hotels || availability || price) {
            Matcher cityMatch = CITY.matcher(consumed.toString());
            while (cityMatch.find()) {
                var words = new ArrayList<String>();
                for (String word : cityMatch.group(1).split(" ")) { if (CITY_STOP.contains(word)) break; words.add(word); }
                if (words.isEmpty()) continue;
                city = String.join(" ", words.stream().map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1)).toList());
                blank(consumed, cityMatch.start(), cityMatch.start(1) + String.join(" ", words).length());
                break;
            }
        }

        Integer choice = null;
        String bareNumber = null;
        Matcher choiceMatch = CHOICE.matcher(consumed.toString().strip().replaceAll("\\s+", " "));
        if (choiceMatch.matches()) {
            choice = number(choiceMatch.group(1));
            if (NUMBER.matcher(choiceMatch.group(1)).matches() && consumed.toString().strip().equals(choiceMatch.group(1))) bareNumber = choiceMatch.group(1);
            blank(consumed, 0, consumed.length());
        } else {
            Matcher numberMatch = NUMBER.matcher(consumed.toString().strip());
            if (numberMatch.matches()) { bareNumber = numberMatch.group(1); blank(consumed, 0, consumed.length()); }
        }

        UUID named = null;
        for (var option : session.options()) {
            if (!option.hotel()) continue;
            String name = normalize(option.name());
            int at = name.length() >= 3 ? consumed.indexOf(name) : -1;
            if (at >= 0) { named = option.id(); blank(consumed, at, at + name.length()); break; }
        }
        if (cancel || listMine) {
            // Hotel names and room numbers after «cancelar» are hints resolved against the user's own reservations.
            blank(consumed, 0, consumed.length());
        }
        boolean simple = true;
        for (String token : consumed.toString().split("[\\s/.,-]+")) {
            if (!token.isEmpty() && !FILLER.contains(token)) { simple = false; break; }
        }
        // Reservation intents never go to the model (no personal data to the provider; writes need a card anyway).
        simple = simple || cancel || listMine || book;
        return new Parsed(n, listMine, cancel, book, price, availability, hotels, confirm, decline, guests, nights, budget,
                dates, city, choice, named, bareNumber, simple);
    }

    private static List<LocalDate> dates(StringBuilder consumed, LocalDate today) {
        var found = new ArrayList<int[]>();
        var values = new java.util.TreeMap<Integer, LocalDate>();
        String text = consumed.toString();
        try {
            Matcher m = RANGE.matcher(text);
            while (m.find()) {
                int month = MONTHS.get(m.group(3));
                Integer year = m.group(4) == null ? null : Integer.parseInt(m.group(4));
                values.put(m.start(), date(year, month, Integer.parseInt(m.group(1)), today));
                values.put(m.start() + 1, date(year, month, Integer.parseInt(m.group(2)), today));
                found.add(new int[] {m.start(), m.end()});
            }
            text = blankAll(consumed, found);
            m = DAY_MONTH.matcher(text);
            while (m.find()) {
                values.put(m.start(), date(m.group(3) == null ? null : Integer.parseInt(m.group(3)), MONTHS.get(m.group(2)),
                        Integer.parseInt(m.group(1)), today));
                found.add(new int[] {m.start(), m.end()});
            }
            text = blankAll(consumed, found);
            m = ISO.matcher(text);
            while (m.find()) {
                values.put(m.start(), LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))));
                found.add(new int[] {m.start(), m.end()});
            }
            text = blankAll(consumed, found);
            m = SLASH.matcher(text);
            while (m.find()) {
                Integer year = m.group(3) == null ? null : Integer.parseInt(m.group(3).length() == 2 ? "20" + m.group(3) : m.group(3));
                values.put(m.start(), date(year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)), today));
                found.add(new int[] {m.start(), m.end()});
            }
            text = blankAll(consumed, found);
            m = RELATIVE.matcher(text);
            while (m.find()) {
                values.put(m.start(), switch (m.group(1)) {
                    case "hoy" -> today;
                    case "manana" -> today.plusDays(1);
                    default -> today.plusDays(2);
                });
                found.add(new int[] {m.start(), m.end()});
            }
            blankAll(consumed, found);
        } catch (java.time.DateTimeException invalid) {
            return List.of(LocalDate.MIN); // Reported as an invalid (past) date.
        }
        return List.copyOf(values.values()).subList(0, Math.min(2, values.size()));
    }

    private static LocalDate date(Integer year, int month, int day, LocalDate today) {
        if (year != null) return LocalDate.of(year, month, day);
        var candidate = LocalDate.of(today.getYear(), month, day);
        return candidate.isBefore(today) ? candidate.plusYears(1) : candidate;
    }

    private static String blankAll(StringBuilder consumed, List<int[]> spans) {
        for (var span : spans) blank(consumed, span[0], span[1]);
        return consumed.toString();
    }

    private static boolean consume(Pattern pattern, String text, StringBuilder consumed) {
        Matcher matcher = pattern.matcher(consumed.toString());
        boolean any = false;
        while (matcher.find()) { blank(consumed, matcher.start(), matcher.end()); any = true; }
        return any;
    }

    private static void blank(StringBuilder text, int from, int to) {
        for (int i = Math.max(0, from); i < Math.min(text.length(), to); i++) text.setCharAt(i, ' ');
    }

    private static Parsed notSimple(String text) {
        return new Parsed(text, false, false, false, false, false, false, false, false, null, null, null, List.of(), null, null,
                null, null, false);
    }

    private static Integer number(String raw) {
        if (raw == null) return null;
        if (raw.matches("\\d{1,3}")) return Integer.parseInt(raw);
        return WORDS.get(raw);
    }

    private static BigDecimal amount(String raw) {
        if (raw == null) return null;
        String value = raw.replace(',', '.');
        try { return new BigDecimal(value).stripTrailingZeros(); } catch (NumberFormatException invalid) { return null; }
    }

    private static String json(String value) {
        return "\"" + value.replace("\\", "").replace("\"", "") + "\"";
    }

    /** Lowercase, no accents; keeps digits, «/», «-», «.» and «,» for dates and amounts. */
    static String normalize(String value) {
        return java.text.Normalizer.normalize(value == null ? "" : value, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9/.,\\- ]", " ").replaceAll("(?<=\\D)[.,]|[.,](?=\\D|$)", " ")
                .replaceAll("\\s+", " ").strip();
    }

    /** Lodging vocabulary: decides whether the model needs catalog tools at all. */
    public static boolean lodgingIntent(String message) {
        return Pattern.compile("\\b(?:hotel(?:es)?|alojamient|hospedaj|hostal|habitaci|reserv|disponib|precio|tarifa|noches?|huesped|"
                + "presupuesto|cuarto|suite|check|estadia|estancia)").matcher(normalize(message)).find();
    }

    /** Whether the deterministic resolver is relevant for this conversation (cheap pre-check, no parsing). */
    static boolean hasHotelOptions(AiToolSession session) {
        return session.options().stream().anyMatch(AiConversationContext.Option::hotel);
    }
}
