package pe.edu.utp.icastay.reservation;

/** FIX-07: business limits shared by reservations, availability search and the AI catalog. */
public final class ReservationLimits {
    /** Maximum guests per reservation; the room capacity can lower it further, never raise it. */
    public static final int MAX_GUESTS = 4;
    /** Business calendar for check-in/check-out dates ("today", past dates). Timestamps stay in UTC. */
    public static final java.time.ZoneId BUSINESS_ZONE = java.time.ZoneId.of("America/Lima");

    /** Calendar date of the business (Peru) at the given instant. */
    public static java.time.LocalDate businessDate(java.time.Instant instant) {
        return java.time.LocalDate.ofInstant(instant, BUSINESS_ZONE);
    }

    private ReservationLimits() {}
}
