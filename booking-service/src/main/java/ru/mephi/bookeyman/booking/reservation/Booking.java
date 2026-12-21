package ru.mephi.bookeyman.booking.reservation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.User;

@Entity
@Table(name = "bookings", indexes = @Index(columnList = "user_id,created_at"))
public class Booking {
    @Id @GeneratedValue private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "room_id")
    private Long roomId;

    @Column(nullable = false)
    private LocalDate startDate;

    @Column(nullable = false)
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BookingStatus status = BookingStatus.PENDING;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private boolean releasePending;

    @Version private long version;

    protected Booking() {}

    Booking(User user, CreateBooking request) {
        this.user = user;
        roomId = request.autoSelect() ? null : request.roomId();
        startDate = request.startDate();
        endDate = request.endDate();
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    BookingResponse response() {
        return new BookingResponse(id, roomId, startDate, endDate, status, createdAt);
    }

    void select(long candidate) {
        requirePending();
        roomId = candidate;
    }

    void confirm() {
        requirePending();
        status = BookingStatus.CONFIRMED;
    }

    void fail(boolean needsRelease) {
        requirePending();
        status = BookingStatus.CANCELLED;
        releasePending = needsRelease && roomId != null;
    }

    void cancel() {
        if (status == BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking still in progress");
        }
        if (status == BookingStatus.CONFIRMED) {
            status = BookingStatus.CANCELLED;
            releasePending = true;
        }
    }

    boolean needsRelease() {
        return releasePending;
    }

    void released() {
        releasePending = false;
    }

    private void requirePending() {
        if (status != BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking already processed");
        }
    }
}
