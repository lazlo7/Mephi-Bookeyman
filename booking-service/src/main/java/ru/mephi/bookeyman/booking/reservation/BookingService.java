package ru.mephi.bookeyman.booking.reservation;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.common.Correlation;

@Service
public class BookingService {
    private static final Logger log = LoggerFactory.getLogger(BookingService.class);
    private final BookingStore store;
    private final HotelClient hotel;

    public BookingService(BookingStore store, HotelClient hotel) {
        this.store = store;
        this.hotel = hotel;
    }

    // Only the store opens transactions. Hotel requests run after each local commit.
    public BookingResult create(
            UUID userId, String userToken, CreateBooking request, Correlation ids) {
        var result = store.start(userId, request, ids);
        BookingResponse pending = result.booking();
        MDC.put("bookingId", pending.id().toString());
        if (!result.created()) {
            log.info("Returning existing booking with status {}", pending.status());
            return result;
        }
        UUID id = pending.id();
        log.info("Booking PENDING");
        try {
            boolean accepted =
                    request.autoSelect()
                            ? confirmRecommended(id, request, userToken)
                            : hotel.confirm(pending);
            if (!accepted) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "No available room");
            }
            BookingResponse confirmed = store.confirm(id);
            log.info("Booking CONFIRMED bookingId={} roomId={}", id, confirmed.roomId());
            return new BookingResult(confirmed, true);
        } catch (RuntimeException failure) {
            boolean rejected =
                    failure instanceof ResponseStatusException ex
                            && (ex.getStatusCode() == HttpStatus.CONFLICT
                                    || ex.getStatusCode() == HttpStatus.NOT_FOUND
                                    || HotelCalls.permanentRejection(ex.getCause()));
            var release = store.fail(id, !rejected);
            log.warn("Booking CANCELLED bookingId={} reason={}", id, failure.getMessage());
            release.ifPresent(this::release);
            throw failure;
        }
    }

    public HotelClient.Recommendations recommend(
            CreateBooking request, String userToken, int page, int size) {
        request.validate();
        return hotel.recommend(request, userToken, page, size);
    }

    private boolean confirmRecommended(UUID id, CreateBooking request, String userToken) {
        int page = 0;
        HotelClient.Recommendations candidates;
        do {
            candidates = hotel.recommend(request, userToken, page, 100);
            for (var candidate : candidates.content()) {
                var booking = store.select(id, candidate.id());
                try {
                    if (hotel.confirm(booking)) return true;
                } catch (ResponseStatusException ex) {
                    if (ex.getStatusCode() != HttpStatus.NOT_FOUND) throw ex;
                }
            }
            page++;
        } while (page < candidates.page().totalPages());
        return false;
    }

    public void cancel(UUID id, UUID userId) {
        MDC.put("bookingId", id.toString());
        var release = store.cancel(id, userId);
        log.info("Booking CANCELLED bookingId={}", id);
        release.ifPresent(this::release);
    }

    void release(BookingResponse booking) {
        try {
            hotel.release(booking);
            store.released(booking.id());
            log.info("Reservation released bookingId={}", booking.id());
        } catch (ResponseStatusException ex) {
            if (HotelCalls.permanentRejection(ex.getCause())) {
                store.stopRetries(booking.id());
            }
            log.warn("Reservation release pending bookingId={}", booking.id());
            throw ex;
        }
    }
}
