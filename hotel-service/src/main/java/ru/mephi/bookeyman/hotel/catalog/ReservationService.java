package ru.mephi.bookeyman.hotel.catalog;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReservationService {
    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);
    private final RoomService rooms;
    private final ReservationRepository reservations;

    public ReservationService(RoomService rooms, ReservationRepository reservations) {
        this.rooms = rooms;
        this.reservations = reservations;
    }

    @Transactional
    public void confirm(long roomId, UUID bookingId, StayDates dates) {
        dates.validate();
        Room room = rooms.lock(roomId);
        var previous = reservations.findById(bookingId);
        if (previous.isPresent()) {
            if (previous.get().matches(roomId, dates)) return;
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Booking already used or released");
        }
        if (!room.isAvailable()
                || reservations.overlaps(roomId, dates.startDate(), dates.endDate())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Room unavailable");
        }
        reservations.save(new RoomReservation(bookingId, room, dates));
        room.recordBooking();
        log.info("Confirming reservation bookingId={} roomId={}", bookingId, roomId);
    }

    @Transactional
    public void release(long roomId, UUID bookingId) {
        Room room = rooms.lock(roomId);
        var previous = reservations.findById(bookingId);
        if (previous.isEmpty()) {
            reservations.save(RoomReservation.releasedBeforeConfirmation(bookingId, room));
        } else {
            var reservation = previous.get();
            if (reservation.roomId() != roomId) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Booking belongs to a different room");
            }
            if (!reservation.release()) return;
        }
        log.info("Releasing reservation bookingId={} roomId={}", bookingId, roomId);
    }
}
