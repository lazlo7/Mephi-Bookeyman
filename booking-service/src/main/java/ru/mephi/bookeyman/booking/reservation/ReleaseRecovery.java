package ru.mephi.bookeyman.booking.reservation;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReleaseRecovery {
    private static final Logger log = LoggerFactory.getLogger(ReleaseRecovery.class);
    private final BookingStore store;
    private final BookingService service;

    public ReleaseRecovery(BookingStore store, BookingService service) {
        this.store = store;
        this.service = service;
    }

    @Scheduled(fixedDelay = 10000, initialDelay = 10000)
    public void recover() {
        recoverDue(Instant.now());
    }

    void recoverDue(Instant now) {
        for (Booking booking : store.claimReleases(now)) {
            var ids = booking.correlation();
            var response = booking.response();
            try (var trace = MDC.putCloseable("traceId", ids.traceId());
                    var request = MDC.putCloseable("requestId", ids.requestId());
                    var id = MDC.putCloseable("bookingId", response.id().toString())) {
                try {
                    service.release(response);
                } catch (RuntimeException ex) {
                    log.warn("Background release failed: {}", ex.getMessage());
                }
            }
        }
    }
}
