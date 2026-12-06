package pe.edu.utp.icastay.room;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import pe.edu.utp.icastay.hotel.HotelService;
import pe.edu.utp.icastay.hotel.HotelView;

/** 04.3: «today» for availability is the Lima calendar date; the hold comparison instant stays UTC. */
class RoomServiceLimaDateTest {
    @Test void limaTodayIsValidBetween19And24Hours() {
        var rooms = mock(RoomRepository.class);
        var hotels = mock(HotelService.class);
        var hotel = UUID.randomUUID();
        var now = Instant.parse("2030-01-02T03:30:00Z"); // 2030-01-01 22:30 in Lima
        when(hotels.findActive(hotel)).thenReturn(Optional.of(new HotelView(hotel, "Oasis", "d", "a", "Ica")));
        when(rooms.findAvailable(eq(hotel), any(), any(), anyInt(), any(), any())).thenReturn(List.of());
        var service = new RoomService(rooms, hotels, Clock.fixed(now, ZoneOffset.UTC));

        assertEquals(Optional.of(List.of()), service.availableLimited(hotel, "2030-01-01", "2030-01-02", 2, 3));
        verify(rooms).findAvailable(eq(hotel), eq(LocalDate.of(2030, 1, 1)), eq(LocalDate.of(2030, 1, 2)), eq(2), eq(now), any());
        var past = assertThrows(ResponseStatusException.class, () -> service.availableLimited(hotel, "2029-12-31", "2030-01-02", 2, 3));
        assertEquals(400, past.getStatusCode().value());
    }
}
