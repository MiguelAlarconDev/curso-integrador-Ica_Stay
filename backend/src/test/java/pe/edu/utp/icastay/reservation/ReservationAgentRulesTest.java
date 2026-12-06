package pe.edu.utp.icastay.reservation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.hotel.HotelService;
import pe.edu.utp.icastay.hotel.HotelView;
import pe.edu.utp.icastay.room.RoomEntity;

/** 04.3: business dates in America/Lima, quoted creation and cancellation of unpaid reservations. */
class ReservationAgentRulesTest {
    // 2030-01-02 01:00 UTC is still 2030-01-01 20:00 in Lima.
    static final Instant NOW = Instant.parse("2030-01-02T01:00:00Z");
    static final UUID GUEST = UUID.randomUUID(), ROOM = UUID.randomUUID(), HOTEL = UUID.randomUUID(), RESERVATION = UUID.randomUUID();
    ReservationRepository reservations;
    ReservationUserRepository users;
    ReservationRoomRepository rooms;
    HotelService hotels;
    ReservationService service;

    @BeforeEach void setUp() {
        reservations = mock(ReservationRepository.class);
        users = mock(ReservationUserRepository.class);
        rooms = mock(ReservationRoomRepository.class);
        hotels = mock(HotelService.class);
        service = new ReservationService(reservations, users, rooms, hotels, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private void bookable(BigDecimal price) {
        var room = mock(RoomEntity.class);
        when(room.getHotelId()).thenReturn(HOTEL);
        when(room.getCapacity()).thenReturn(4);
        when(room.getPricePerNight()).thenReturn(price);
        when(room.getCurrency()).thenReturn("PEN");
        when(users.existsByIdAndStatus(GUEST, "ACTIVE")).thenReturn(true);
        when(rooms.findByIdAndStatus(ROOM, "ACTIVE")).thenReturn(Optional.of(room));
        when(hotels.findActiveForBooking(HOTEL)).thenReturn(Optional.of(new HotelView(HOTEL, "Oasis", "d", "a", "Ica")));
        when(reservations.findOverlapping(any(), any(), any())).thenReturn(List.of());
        when(reservations.save(any(ReservationEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test void todayInLimaIsBookableAlthoughUtcIsAlreadyTomorrow() {
        bookable(new BigDecimal("150.00"));
        var created = service.create(GUEST, new CreateReservationRequest(ROOM, LocalDate.of(2030, 1, 1), LocalDate.of(2030, 1, 3), 2));
        assertEquals("PENDING_PAYMENT", created.status());
        assertEquals(NOW.plusSeconds(900), created.expiresAt(), "Hold timestamp stays UTC instant + 15 min");
        var past = assertThrows(ResponseStatusException.class, () -> service.create(GUEST,
                new CreateReservationRequest(ROOM, LocalDate.of(2029, 12, 31), LocalDate.of(2030, 1, 2), 2)));
        assertEquals(400, past.getStatusCode().value());
    }

    @Test void quotedCreationRejectsAChangedTotal() {
        bookable(new BigDecimal("160.00"));
        var request = new CreateReservationRequest(ROOM, LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 2);
        assertThrows(ReservationService.QuoteChangedException.class,
                () -> service.createQuoted(GUEST, request, new BigDecimal("300.00"), "PEN"));
        assertEquals(new BigDecimal("320.00"), service.createQuoted(GUEST, request, new BigDecimal("320"), "PEN").totalAmount());
        assertThrows(ReservationService.QuoteChangedException.class,
                () -> service.createQuoted(GUEST, request, new BigDecimal("320"), "USD"));
    }

    @Test void cancelsOnlyOwnPendingReservationsLockingRoomFirst() {
        var pending = ReservationEntity.pendingPayment(GUEST, ROOM, LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 2,
                NOW.plusSeconds(600), new BigDecimal("150"), new BigDecimal("300"), "PEN");
        when(reservations.findOwnedRoomId(RESERVATION, GUEST)).thenReturn(Optional.of(ROOM));
        when(rooms.findForPayment(ROOM)).thenReturn(Optional.of(mock(RoomEntity.class)));
        when(reservations.findOwnedForUpdate(RESERVATION, GUEST)).thenReturn(Optional.of(pending));
        when(reservations.findUserDetail(GUEST, RESERVATION)).thenReturn(Optional.of(new UserReservationView(RESERVATION, HOTEL,
                "Oasis", ROOM, "101", LocalDate.of(2030, 1, 2), LocalDate.of(2030, 1, 4), 2, "CANCELLED", NOW.plusSeconds(600),
                new BigDecimal("150"), new BigDecimal("300"), "PEN", NOW)));
        assertEquals("CANCELLED", service.cancelOwnPending(GUEST, RESERVATION).status());
        assertEquals("CANCELLED", pending.getStatus());
        var order = inOrder(reservations, rooms);
        order.verify(rooms).findForPayment(ROOM);
        order.verify(reservations).findOwnedForUpdate(RESERVATION, GUEST);

        // Already cancelled (or paid): 409, nothing changes.
        var conflict = assertThrows(ResponseStatusException.class, () -> service.cancelOwnPending(GUEST, RESERVATION));
        assertEquals(409, conflict.getStatusCode().value());
        // Another user's reservation is invisible.
        var other = UUID.randomUUID();
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> service.cancelOwnPending(other, RESERVATION)).getStatusCode().value());
    }
}
