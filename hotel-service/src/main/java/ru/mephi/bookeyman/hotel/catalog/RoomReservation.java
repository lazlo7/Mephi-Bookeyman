package ru.mephi.bookeyman.hotel.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(
        name = "room_reservations",
        indexes = @Index(columnList = "room_id, released, start_date, end_date"))
public class RoomReservation {
    @Id
    @Column(name = "booking_id")
    private UUID bookingId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(nullable = false)
    private boolean released;

    @Version private Long version;

    protected RoomReservation() {}

    RoomReservation(UUID bookingId, Room room, StayDates dates) {
        this.bookingId = bookingId;
        this.room = room;
        this.startDate = dates.startDate();
        this.endDate = dates.endDate();
    }

    // A timed-out confirmation can arrive after its release.
    static RoomReservation releasedBeforeConfirmation(UUID bookingId, Room room) {
        var reservation = new RoomReservation();
        reservation.bookingId = bookingId;
        reservation.room = room;
        reservation.released = true;
        return reservation;
    }

    long roomId() {
        return room.getId();
    }

    boolean matches(long roomId, StayDates dates) {
        return !released
                && roomId() == roomId
                && startDate.equals(dates.startDate())
                && endDate.equals(dates.endDate());
    }

    boolean release() {
        if (released) return false;
        released = true;
        room.cancelBooking();
        return true;
    }

    long nightsWithin(StayDates period) {
        LocalDate from = startDate.isBefore(period.startDate()) ? period.startDate() : startDate;
        LocalDate to = endDate.isAfter(period.endDate()) ? period.endDate() : endDate;
        return ChronoUnit.DAYS.between(from, to);
    }
}
