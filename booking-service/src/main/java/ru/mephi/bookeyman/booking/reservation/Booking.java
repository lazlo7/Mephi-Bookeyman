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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.User;
import ru.mephi.bookeyman.common.Correlation;

@Entity
@Table(
        name = "bookings",
        indexes = {
            @Index(columnList = "user_id,created_at"),
            @Index(columnList = "next_release_at")
        },
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "request_id"}))
public class Booking {
    @Id @GeneratedValue private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "request_id", nullable = false, length = 64)
    private String requestId;

    @Column(nullable = false, length = 64)
    private String traceId;

    @Column(nullable = false)
    private boolean autoSelect;

    private Long requestedHotelId;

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

    @Column(name = "next_release_at")
    private Instant nextReleaseAt;

    @Column(nullable = false)
    private int releaseAttempts;

    @Version private long version;

    protected Booking() {}

    Booking(User user, CreateBooking request, Correlation ids) {
        this.user = user;
        requestId = ids.requestId();
        traceId = ids.traceId();
        autoSelect = request.autoSelect();
        requestedHotelId = autoSelect ? request.hotelId() : null;
        roomId = request.autoSelect() ? null : request.roomId();
        startDate = request.startDate();
        endDate = request.endDate();
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    Correlation correlation() {
        return new Correlation(requestId, traceId);
    }

    boolean matches(CreateBooking request) {
        return autoSelect == request.autoSelect()
                && startDate.equals(request.startDate())
                && endDate.equals(request.endDate())
                && (autoSelect
                        ? Objects.equals(requestedHotelId, request.hotelId())
                        : Objects.equals(roomId, request.roomId()));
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
        if (needsRelease && roomId != null) scheduleRelease();
    }

    void cancel() {
        if (status == BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking still in progress");
        }
        if (status == BookingStatus.CONFIRMED) {
            status = BookingStatus.CANCELLED;
            scheduleRelease();
        }
    }

    boolean needsRelease() {
        return releasePending;
    }

    private void scheduleRelease() {
        releasePending = true;
        nextReleaseAt = Instant.now().plusSeconds(30);
    }

    void startRetry(Instant now) {
        releaseAttempts++;
        nextReleaseAt = releaseAttempts < 3 ? now.plusSeconds(30) : null;
    }

    void released() {
        releasePending = false;
        stopRetries();
    }

    void stopRetries() {
        nextReleaseAt = null;
    }

    private void requirePending() {
        if (status != BookingStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Booking already processed");
        }
    }
}
