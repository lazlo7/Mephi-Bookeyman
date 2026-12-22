package ru.mephi.bookeyman.booking.reservation;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface BookingRepository extends JpaRepository<Booking, UUID> {
    Optional<Booking> findByUserIdAndRequestId(UUID userId, String requestId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Booking> findTop10ByNextReleaseAtLessThanEqualOrderByNextReleaseAt(Instant now);

    Page<Booking> findByUserId(UUID userId, Pageable page);

    Optional<Booking> findByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Booking> findForUpdateByIdAndUserId(UUID id, UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Booking> findForUpdateById(UUID id);
}
