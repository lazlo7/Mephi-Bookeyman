package ru.mephi.bookeyman.hotel.catalog;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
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
    private final ReservationRepository reservations;

    public RoomService(
            RoomRepository rooms, HotelService hotels, ReservationRepository reservations) {
        this.rooms = rooms;
        this.hotels = hotels;
        this.reservations = reservations;
    }

    public Page<RoomResponse> list(
            Long hotelId, boolean available, StayDates dates, Pageable page) {
        if (dates.startDate() != null || dates.endDate() != null) dates.validate();
        return rooms.findRooms(hotelId, available, dates.startDate(), dates.endDate(), page)
                .map(RoomResponse::from);
    }

    public RoomResponse get(long id) {
        return RoomResponse.from(find(id));
    }

    public Page<RoomStatistics> statistics(Long hotelId, StayDates period, Pageable page) {
        period.validate();
        var result = rooms.findRooms(hotelId, null, null, null, page);
        if (result.isEmpty()) return new PageImpl<>(List.of(), page, result.getTotalElements());
        var ids = result.stream().map(Room::getId).toList();
        var byRoom =
                reservations.inPeriod(ids, period.startDate(), period.endDate()).stream()
                        .collect(Collectors.groupingBy(RoomReservation::roomId));
        return result.map(
                room ->
                        RoomStatistics.from(
                                room, byRoom.getOrDefault(room.getId(), List.of()), period));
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
        Room room = lock(id);
        reservations.deleteByRoomIdAndReleasedTrue(id);
        rooms.delete(room);
    }

    @Transactional
    public Room lock(long id) {
        return rooms.lockById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
    }

    private Room find(long id) {
        return rooms.findById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Room not found"));
    }
}
