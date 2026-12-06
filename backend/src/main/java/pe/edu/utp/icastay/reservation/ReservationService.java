package pe.edu.utp.icastay.reservation;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import java.util.List;
import java.util.UUID;
import java.time.temporal.ChronoUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.hotel.HotelService;
import pe.edu.utp.icastay.room.RoomEntity;

@Service
public class ReservationService {
    private static final String ACTIVE_STATUS = "ACTIVE";
    private static final String CONFIRMED_STATUS = "CONFIRMED";
    private static final String PENDING_PAYMENT_STATUS = "PENDING_PAYMENT";
    private static final long HOLD_MINUTES = 15;

    private final ReservationRepository reservations;
    private final ReservationUserRepository users;
    private final ReservationRoomRepository rooms;
    private final HotelService hotels;
    private final Clock clock;

    @Autowired
    public ReservationService(
            ReservationRepository reservations,
            ReservationUserRepository users,
            ReservationRoomRepository rooms,
            HotelService hotels) {
        this(reservations, users, rooms, hotels, Clock.systemUTC());
    }

    ReservationService(
            ReservationRepository reservations,
            ReservationUserRepository users,
            ReservationRoomRepository rooms,
            HotelService hotels,
            Clock clock) {
        this.reservations = reservations;
        this.users = users;
        this.rooms = rooms;
        this.hotels = hotels;
        this.clock = clock;
    }

    @Transactional
    public ReservationView create(UUID guestUserId, CreateReservationRequest request) {
        if (request.checkOut() == null || request.checkIn() == null
                || !request.checkOut().isAfter(request.checkIn())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "checkOut debe ser posterior a checkIn");
        }
        if (request.guests() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "guests debe ser mayor que 0");
        }
        if (request.guests() > ReservationLimits.MAX_GUESTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "guests no puede superar " + ReservationLimits.MAX_GUESTS + " por reserva");
        }
        if (request.checkIn().isBefore(ReservationLimits.businessDate(clock.instant()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "checkIn no puede ser anterior a hoy (hora de Peru)");
        }
        if (!users.existsByIdAndStatus(guestUserId, ACTIVE_STATUS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        RoomEntity room = rooms.findByIdAndStatus(request.roomId(), ACTIVE_STATUS)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (hotels.findActiveForBooking(room.getHotelId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (request.guests() > room.getCapacity()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "guests supera la capacidad de la habitacion");
        }

        Instant now = Instant.now(clock);
        if (hasBlockingOverlap(request, now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "habitacion no disponible");
        }

        long nights = ChronoUnit.DAYS.between(request.checkIn(), request.checkOut());
        BigDecimal nightlyPriceSnapshot = room.getPricePerNight();
        BigDecimal totalAmount = nightlyPriceSnapshot.multiply(BigDecimal.valueOf(nights));
        ReservationEntity reservation = ReservationEntity.pendingPayment(
                guestUserId,
                request.roomId(),
                request.checkIn(),
                request.checkOut(),
                request.guests(),
                now.plus(HOLD_MINUTES, ChronoUnit.MINUTES),
                nightlyPriceSnapshot,
                totalAmount,
                room.getCurrency());

        return toView(reservations.save(reservation));
    }

    /**
     * Creates the reservation only if the server-computed total still equals the total the user confirmed.
     * Runs in one transaction with the room row locked by {@link #create}: a changed price rolls everything back.
     */
    @Transactional
    public ReservationView createQuoted(UUID guestUserId, CreateReservationRequest request,
            BigDecimal expectedTotal, String expectedCurrency) {
        ReservationView created = create(guestUserId, request);
        if (expectedTotal == null || created.totalAmount().compareTo(expectedTotal) != 0
                || !created.currency().equals(expectedCurrency)) {
            throw new QuoteChangedException();
        }
        return created;
    }

    /** Thrown inside the booking transaction when the confirmed total no longer matches; forces a rollback. */
    public static final class QuoteChangedException extends ResponseStatusException {
        public QuoteChangedException() { super(HttpStatus.CONFLICT, "el precio cambio"); }
    }

    /**
     * Cancels an unpaid reservation owned by the user. Paid (CONFIRMED) reservations are not cancellable here: there is
     * no refund policy yet. Locks room then reservation, the same order as payments, so both serialize.
     */
    @Transactional
    public UserReservationView cancelOwnPending(UUID guestUserId, UUID reservationId) {
        UUID roomId = reservations.findOwnedRoomId(reservationId, guestUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        rooms.findForPayment(roomId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        ReservationEntity reservation = reservations.findOwnedForUpdate(reservationId, guestUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!PENDING_PAYMENT_STATUS.equals(reservation.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "solo se cancelan reservas pendientes de pago");
        }
        reservation.cancel(clock.instant());
        reservations.flush();
        return findOwn(guestUserId, reservationId);
    }

    @Transactional(readOnly = true)
    public UserReservationPage listOwn(UUID guestUserId, int page) {
        if (page < 0 || (long) page * 20 > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "pagina invalida");
        }
        Instant now = clock.instant();
        var result = reservations.findUserPage(guestUserId, PageRequest.of(page, 20));
        return new UserReservationPage(result.getContent().stream().map(item -> item.evaluatedAt(now)).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    // The caller owns the transaction that also persists the payment attempt.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void processPayment(UUID guestUserId, UUID reservationId, boolean approved) {
        UUID roomId = reservations.findOwnedRoomId(reservationId, guestUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        rooms.findForPayment(roomId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        ReservationEntity reservation = reservations.findOwnedForUpdate(reservationId, guestUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Instant now = clock.instant(); // Evaluate only after both locks have been acquired.
        if (!PENDING_PAYMENT_STATUS.equals(reservation.getStatus())
                || reservation.getExpiresAt() == null || !reservation.getExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "reserva no admite pagos");
        }
        if (approved) {
            boolean occupied = reservations.findOverlapping(roomId, reservation.getCheckIn(), reservation.getCheckOut())
                    .stream().filter(other -> !other.getId().equals(reservationId))
                    .anyMatch(other -> CONFIRMED_STATUS.equals(other.getStatus())
                            || (PENDING_PAYMENT_STATUS.equals(other.getStatus()) && other.getExpiresAt() != null
                            && other.getExpiresAt().isAfter(now)));
            if (occupied) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "habitacion no disponible");
            }
            reservation.confirm(now);
        }
    }

    @Transactional(readOnly = true)
    public UserReservationView findOwn(UUID guestUserId, UUID id) {
        Instant now = clock.instant();
        return reservations.findUserDetail(guestUserId, id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND)).evaluatedAt(now);
    }

    @Transactional(readOnly = true)
    public AdminReservationPage listAssigned(UUID adminId, int page, int size, String status,
            LocalDate from, LocalDate to) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE
                || (status != null && !Set.of("PENDING_PAYMENT", "CONFIRMED", "CANCELLED", "EXPIRED").contains(status))
                || (from != null && to != null && from.isAfter(to))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "filtros de reservas invalidos");
        }
        UUID hotelId = hotels.findAssigned(adminId).id();
        var result = reservations.findAdminPage(hotelId, status, from, to, PageRequest.of(page, size));
        return new AdminReservationPage(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminReservationView findAssigned(UUID adminId, UUID reservationId) {
        UUID hotelId = hotels.findAssigned(adminId).id();
        return reservations.findAdminDetail(hotelId, reservationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private boolean hasBlockingOverlap(CreateReservationRequest request, Instant now) {
        List<ReservationEntity> overlapping = reservations.findOverlapping(
                request.roomId(), request.checkIn(), request.checkOut());
        return overlapping.stream().anyMatch(reservation ->
                CONFIRMED_STATUS.equals(reservation.getStatus())
                        || (PENDING_PAYMENT_STATUS.equals(reservation.getStatus())
                        && reservation.getExpiresAt() != null
                        && reservation.getExpiresAt().isAfter(now)));
    }

    private ReservationView toView(ReservationEntity reservation) {
        return new ReservationView(
                reservation.getId(),
                reservation.getGuestUserId(),
                reservation.getRoomId(),
                reservation.getCheckIn(),
                reservation.getCheckOut(),
                reservation.getGuests(),
                reservation.getStatus(),
                reservation.getExpiresAt(),
                reservation.getNightlyPriceSnapshot(),
                reservation.getTotalAmount(),
                reservation.getCurrency());
    }
}
