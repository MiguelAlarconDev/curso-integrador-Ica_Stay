package pe.edu.utp.icastay.reservation;

/** FIX-07: business limits shared by reservations, availability search and the AI catalog. */
public final class ReservationLimits {
    /** Maximum guests per reservation; the room capacity can lower it further, never raise it. */
    public static final int MAX_GUESTS = 4;

    private ReservationLimits() {}
}
