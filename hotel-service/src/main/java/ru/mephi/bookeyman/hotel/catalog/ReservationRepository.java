package ru.mephi.bookeyman.hotel.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ReservationRepository extends JpaRepository<RoomReservation, UUID> {
    @Query(
            """
            select count(b) > 0 from RoomReservation b
            where b.room.id = :roomId and b.released = false
            and b.startDate < :endDate and b.endDate > :startDate
            """)
    boolean overlaps(long roomId, LocalDate startDate, LocalDate endDate);

    @Query(
            """
            select b from RoomReservation b
            where b.room.id in :roomIds and b.released = false
            and b.startDate < :endDate and b.endDate > :startDate
            """)
    List<RoomReservation> inPeriod(List<Long> roomIds, LocalDate startDate, LocalDate endDate);

    void deleteByRoomIdAndReleasedTrue(long roomId);
}
