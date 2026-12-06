package pe.edu.utp.icastay.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "reservations")
public class ReservationEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "guest_user_id", nullable = false)
    private UUID guestUserId;

    @Column(name = "room_id", nullable = false)
    private UUID roomId;

    @Column(name = "check_in", nullable = false)
    private LocalDate checkIn;

    @Column(name = "check_out", nullable = false)
    private LocalDate checkOut;

    @Column(nullable = false)
    private int guests;

    @Column(nullable = false, length = 20)
    private String status;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "nightly_price_snapshot", nullable = false, precision = 12, scale = 2)
    private BigDecimal nightlyPriceSnapshot;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false, insertable = false)
    private Instant updatedAt;

    protected ReservationEntity() {
    }

    void cancel(Instant now) {
        status = "CANCELLED";
        updatedAt = now;
    }

    void confirm(Instant now) {
        status = "CONFIRMED";
        updatedAt = now;
    }

    static ReservationEntity pendingPayment(
            UUID guestUserId,
            UUID roomId,
            LocalDate checkIn,
            LocalDate checkOut,
            int guests,
            Instant expiresAt,
            BigDecimal nightlyPriceSnapshot,
            BigDecimal totalAmount,
            String currency) {
        ReservationEntity reservation = new ReservationEntity();
        reservation.guestUserId = guestUserId;
        reservation.roomId = roomId;
        reservation.checkIn = checkIn;
        reservation.checkOut = checkOut;
        reservation.guests = guests;
        reservation.status = "PENDING_PAYMENT";
        reservation.expiresAt = expiresAt;
        reservation.nightlyPriceSnapshot = nightlyPriceSnapshot;
        reservation.totalAmount = totalAmount;
        reservation.currency = currency;
        return reservation;
    }

    public UUID getId() { return id; }
    public UUID getGuestUserId() { return guestUserId; }
    public UUID getRoomId() { return roomId; }
    public LocalDate getCheckIn() { return checkIn; }
    public LocalDate getCheckOut() { return checkOut; }
    public int getGuests() { return guests; }
    public String getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public BigDecimal getNightlyPriceSnapshot() { return nightlyPriceSnapshot; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getCurrency() { return currency; }
}
