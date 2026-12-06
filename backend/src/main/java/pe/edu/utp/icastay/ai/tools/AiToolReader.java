package pe.edu.utp.icastay.ai.tools;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.icastay.hotel.HotelPage;
import pe.edu.utp.icastay.hotel.HotelService;
import pe.edu.utp.icastay.hotel.HotelView;
import pe.edu.utp.icastay.room.RoomService;
import pe.edu.utp.icastay.room.RoomView;

/** Read-only, time-bounded access to existing public services. No SQL or filters come from the model. */
@Service
public class AiToolReader {
    private final HotelService hotels;
    private final RoomService rooms;
    private final EntityManager entityManager;

    public AiToolReader(HotelService hotels, RoomService rooms, EntityManager entityManager) {
        this.hotels = hotels; this.rooms = rooms; this.entityManager = entityManager;
    }

    @Transactional(readOnly = true, timeout = 3)
    public HotelPage search(String name, String city, int page, int size) {
        bound();
        return hotels.listActive(page, size, name, city);
    }

    @Transactional(readOnly = true, timeout = 3)
    public Optional<HotelView> hotel(UUID id) {
        bound();
        return hotels.findActive(id);
    }

    /** Active published rooms (no dates) or available rooms (dates and guests), at most three. */
    @Transactional(readOnly = true, timeout = 3)
    public Optional<List<RoomView>> rooms(UUID hotelId, String checkIn, String checkOut, Integer guests) {
        bound();
        return rooms.availableLimited(hotelId, checkIn, checkOut, guests, 3);
    }

    /** Full availability check for one hotel, used to confirm a specific room before pricing. */
    @Transactional(readOnly = true, timeout = 3)
    public Optional<List<RoomView>> availableRooms(UUID hotelId, String checkIn, String checkOut, int guests) {
        bound();
        return rooms.available(hotelId, checkIn, checkOut, guests);
    }

    private void bound() {
        // Transaction-local limits, same as the deterministic catalog reader.
        entityManager.createNativeQuery("select set_config('statement_timeout', '2000', true)").getSingleResult();
        entityManager.createNativeQuery("select set_config('lock_timeout', '1000', true)").getSingleResult();
    }
}
