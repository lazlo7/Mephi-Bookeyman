package ru.mephi.bookeyman.booking.reservation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.UserRepository;
import ru.mephi.bookeyman.common.Correlation;

@Service
@Transactional
public class BookingStore {
    private final BookingRepository bookings;
    private final UserRepository users;

    public BookingStore(BookingRepository bookings, UserRepository users) {
        this.bookings = bookings;
        this.users = users;
    }

    public BookingResult start(UUID userId, CreateBooking request, Correlation ids) {
        // Serialize only the lookup and insert per user. No lock is held during Hotel calls.
        var user =
                users.findForUpdateById(userId)
                        .orElseThrow(
                                () ->
                                        new ResponseStatusException(
                                                HttpStatus.UNAUTHORIZED,
                                                "Account no longer exists"));
        var existing = bookings.findByUserIdAndRequestId(userId, ids.requestId());
        if (existing.isPresent()) {
            if (!existing.get().matches(request)) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT, "Request ID already used for a different booking");
            }
            return new BookingResult(existing.get().response(), false);
        }
        request.validate();
        return new BookingResult(bookings.save(new Booking(user, request, ids)).response(), true);
    }

    public List<Booking> claimReleases(Instant now) {
        var due = bookings.findTop10ByNextReleaseAtLessThanEqualOrderByNextReleaseAt(now);
        due.forEach(booking -> booking.startRetry(now));
        return due;
    }

    public BookingResponse select(UUID id, long roomId) {
        Booking booking = bookings.findById(id).orElseThrow();
        booking.select(roomId);
        return booking.response();
    }

    public BookingResponse confirm(UUID id) {
        Booking booking = bookings.findById(id).orElseThrow();
        booking.confirm();
        return booking.response();
    }

    public Optional<BookingResponse> fail(UUID id, boolean uncertain) {
        Booking booking = bookings.findById(id).orElseThrow();
        booking.fail(uncertain);
        return releaseRequest(booking);
    }

    public Optional<BookingResponse> cancel(UUID id, UUID userId) {
        Booking booking =
                bookings.findForUpdateByIdAndUserId(id, userId).orElseThrow(BookingStore::notFound);
        booking.cancel();
        return releaseRequest(booking);
    }

    public void released(UUID id) {
        bookings.findForUpdateById(id).orElseThrow().released();
    }

    public void stopRetries(UUID id) {
        bookings.findForUpdateById(id).orElseThrow().stopRetries();
    }

    @Transactional(readOnly = true)
    public BookingResponse get(UUID id, UUID userId) {
        return bookings.findByIdAndUserId(id, userId)
                .orElseThrow(BookingStore::notFound)
                .response();
    }

    @Transactional(readOnly = true)
    public Page<BookingResponse> history(UUID userId, Pageable page) {
        return bookings.findByUserId(userId, page).map(Booking::response);
    }

    private Optional<BookingResponse> releaseRequest(Booking booking) {
        return booking.needsRelease() ? Optional.of(booking.response()) : Optional.empty();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found");
    }
}
