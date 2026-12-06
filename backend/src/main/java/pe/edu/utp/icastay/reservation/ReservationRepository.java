package pe.edu.utp.icastay.reservation;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface ReservationRepository extends JpaRepository<ReservationEntity, UUID> {

    @Query("select r.roomId from ReservationEntity r where r.id = :id and r.guestUserId = :guestId")
    Optional<UUID> findOwnedRoomId(@Param("id") UUID id, @Param("guestId") UUID guestId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReservationEntity r where r.id = :id and r.guestUserId = :guestId")
    Optional<ReservationEntity> findOwnedForUpdate(@Param("id") UUID id, @Param("guestId") UUID guestId);

    /** 04.4.3: idempotency key of an assistant operation, written in the same transaction as the reservation change. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query(value = """
            insert into ai_reservation_operations(action_id, operation, guest_user_id, reservation_id)
            values (:actionId, :operation, :guestId, :reservationId)
            """, nativeQuery = true)
    int insertAiOperation(@Param("actionId") UUID actionId, @Param("operation") String operation,
            @Param("guestId") UUID guestId, @Param("reservationId") UUID reservationId);

    /** Rows of [reservation_id, guest_user_id, operation]; at most one (primary key). */
    @Query(value = "select reservation_id, guest_user_id, operation from ai_reservation_operations where action_id = :actionId",
            nativeQuery = true)
    List<Object[]> findAiOperation(@Param("actionId") UUID actionId);

    String USER_SELECT = """
            select new pe.edu.utp.icastay.reservation.UserReservationView(
                r.id, hotel.id, hotel.name, room.id, room.number, r.checkIn, r.checkOut,
                r.guests, r.status, r.expiresAt, r.nightlyPriceSnapshot, r.totalAmount, r.currency, r.createdAt)
            """;
    String USER_FROM = """
            from ReservationEntity r
            join RoomEntity room on room.id = r.roomId
            join HotelEntity hotel on hotel.id = room.hotelId
            where r.guestUserId = :guestUserId
            """;

    @Query(value = USER_SELECT + USER_FROM + " order by r.createdAt desc, r.id desc",
            countQuery = "select count(r.id) from ReservationEntity r where r.guestUserId = :guestUserId")
    Page<UserReservationView> findUserPage(@Param("guestUserId") UUID guestUserId, Pageable pageable);

    @Query(USER_SELECT + USER_FROM + " and r.id = :id")
    Optional<UserReservationView> findUserDetail(@Param("guestUserId") UUID guestUserId, @Param("id") UUID id);

    String ADMIN_SELECT = """
            select new pe.edu.utp.icastay.reservation.AdminReservationView(
                r.id, r.checkIn, r.checkOut, r.guests, r.status, r.expiresAt,
                r.nightlyPriceSnapshot, r.totalAmount, r.currency, r.createdAt,
                room.id, room.number, guest.id, guest.name, guest.email)
            """;
    String ADMIN_FROM = """
            from ReservationEntity r
            join RoomEntity room on room.id = r.roomId
            join UserEntity guest on guest.id = r.guestUserId
            where room.hotelId = :hotelId
            """;
    String ADMIN_FILTERS = """
            and r.status = coalesce(:status, r.status)
            and r.checkOut > coalesce(:fromDate, r.checkIn)
            and r.checkIn <= coalesce(:toDate, r.checkIn)
            """;

    @Query(value = ADMIN_SELECT + ADMIN_FROM + ADMIN_FILTERS + " order by r.createdAt desc, r.id desc",
            countQuery = "select count(r.id) " + ADMIN_FROM + ADMIN_FILTERS)
    Page<AdminReservationView> findAdminPage(@Param("hotelId") UUID hotelId,
            @Param("status") String status, @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate, Pageable pageable);

    @Query(ADMIN_SELECT + ADMIN_FROM + " and r.id = :id")
    Optional<AdminReservationView> findAdminDetail(@Param("hotelId") UUID hotelId, @Param("id") UUID id);

    @Query("""
            select r
            from ReservationEntity r
            where r.roomId = :roomId
              and r.checkIn < :requestedCheckOut
              and r.checkOut > :requestedCheckIn
            """)
    List<ReservationEntity> findOverlapping(
            @Param("roomId") UUID roomId,
            @Param("requestedCheckIn") LocalDate requestedCheckIn,
            @Param("requestedCheckOut") LocalDate requestedCheckOut);
}
