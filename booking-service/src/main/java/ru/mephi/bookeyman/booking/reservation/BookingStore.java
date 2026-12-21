package ru.mephi.bookeyman.booking.reservation;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.UserRepository;

@Service
@Transactional
public class BookingStore {
    private final BookingRepository bookings;
    private final UserRepository users;

    public BookingStore(BookingRepository bookings, UserRepository users) {
        this.bookings = bookings;
        this.users = users;
    }

    public BookingResponse start(UUID userId, CreateBooking request) {
        return bookings.save(new Booking(users.getReferenceById(userId), request)).response();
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
