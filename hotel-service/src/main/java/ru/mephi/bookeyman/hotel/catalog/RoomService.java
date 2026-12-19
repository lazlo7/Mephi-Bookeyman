package ru.mephi.bookeyman.hotel.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateRoom;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.RoomResponse;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.UpdateRoom;

@Service
@Transactional(readOnly = true)
public class RoomService {
    private final RoomRepository rooms;
    private final HotelService hotels;

    public RoomService(RoomRepository rooms, HotelService hotels) {
        this.rooms = rooms;
        this.hotels = hotels;
    }

    public Page<RoomResponse> list(Long hotelId, boolean available, Pageable page) {
        return rooms.findRooms(hotelId, available, page).map(RoomResponse::from);
    }

    public RoomResponse get(long id) {
        return RoomResponse.from(find(id));
    }

    @Transactional
    public RoomResponse create(CreateRoom request) {
        Hotel hotel = hotels.get(request.hotelId());
        Room room = new Room(hotel, request.number(), !Boolean.FALSE.equals(request.available()));
        return RoomResponse.from(rooms.save(room));
    }

    @Transactional
    public RoomResponse update(long id, UpdateRoom changes) {
        if ((changes.number() == null && changes.available() == null)
                || (changes.number() != null && changes.number().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid room changes");
        }
        Room room = find(id);
        room.update(changes.number(), changes.available());
        return RoomResponse.from(room);
    }

    @Transactional
    public void delete(long id) {
        rooms.delete(find(id));
    }

    private Room find(long id) {
        return rooms.findById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
    }
}
