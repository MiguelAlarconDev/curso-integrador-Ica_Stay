package pe.edu.utp.icastay.ai;

import java.util.regex.Pattern;

/** Conservative patterns, not a general-purpose DLP classifier. Never logs inspected text. */
final class AiHistoryPrivacy {
    private static final String LABEL = "(?:contrase[nñ]as?|passwords?|passwd|secretos?|secrets?|tokens?|clave(?: de acceso)?|api[ _-]?key|"
            + "authorization|bearer|correo|email|tel[eé]fono|dni|pasaporte|passport|cvv|cvc|pin|iban|cci|"
            + "cuenta bancaria|tarjeta|card.number)";
    private static final Pattern IDENTIFIER = Pattern.compile(
            "(?iu)([\\w.+-]+\\s*@\\s*[\\w.-]+\\.[a-z]{2,}|[a-z0-9_/-]{40,}|"
            + "(?:\\d[ .()+-]?){8,}|\\beyJ[a-z0-9_-]+\\.[a-z0-9_-]+\\.[a-z0-9_-]+|"
            + "\\b(?:gsk_|sk-)[a-z0-9_-]+|\\b[a-z]{2}\\d{2}[a-z0-9]{11,30}\\b)");
    private static final Pattern DISCLOSURE = Pattern.compile(
            "(?iu)(\\b(?:mi|mis|nuestro|nuestra|my)\\s+" + LABEL + "\\b|"
            + "\\b" + LABEL + "\\s*[\"']?\\s*[:=]\\s*\\S+|"
            + "\\b(?:contrase[nñ]as?|passwords?|passwd|secretos?|secrets?|tokens?|clave(?: de acceso)?|"
            + "api[ _-]?key|cvv|cvc|pin)\\s+(?:es|is)\\s+\\S+|"
            + "\\b" + LABEL + "\\s+(?:(?:es|is)\\s+)?"
            + "(?!(?:para|de|del|desde|en|por|con|un|una|y|o|ni|no|nunca|segur[oa]s?|debe|puede|sirve|caduca|expira|"
            + "son|se|es|is)\\b)[\\p{L}\\p{N}_@/+.-]+|"
            + "\\b(?:me llamo|mi nombre(?: completo)?(?: es)?|nombre completo|mi direcci[oó]n|"
            + "vivo en|domicilio|fecha de nacimiento)\\b|"
            + "\\b(?:mi|mis|nuestra|my)\\s+reservas?\\b|"
            + "\\b(?:reserva|reservation|booking)(?:\\s+(?:n[uú]mero|c[oó]digo|id))?\\s*[:=#]\\s*\\S+|"
            + "\\b(?:reserva|reservation|booking)\\s+[a-z0-9-]*\\d[a-z0-9-]*\\b|"
            + "\\b(?:reserva|habitaci[oó]n)\\s+a nombre de\\b)");
    private AiHistoryPrivacy() {}
    static boolean mayStore(String question, String answer) {
        return question != null && answer != null && answer.length() <= 16000
                && safe(question) && safe(answer);
    }

    private static boolean safe(String text) {
        String normalized = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKC)
                .replaceAll("\\p{Cf}", "");
        normalized = withoutDates(normalized);
        return !IDENTIFIER.matcher(normalized).find() && !DISCLOSURE.matcher(normalized).find();
    }

    private static String withoutDates(String value) {
        return Pattern.compile("\\b[0-9]{4}-[0-9]{2}-[0-9]{2}\\b").matcher(value).replaceAll(match -> {
            try { java.time.LocalDate.parse(match.group()); return "[fecha]"; }
            catch (java.time.DateTimeException invalid) { return match.group(); }
        });
    }
}
