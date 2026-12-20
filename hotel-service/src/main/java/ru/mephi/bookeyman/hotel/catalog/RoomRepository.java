package ru.mephi.bookeyman.hotel.catalog;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RoomRepository extends JpaRepository<Room, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    Optional<Room> lockById(long id);

    @Query(
            """
            select r from Room r
            where (:hotelId is null or r.hotel.id = :hotelId)
              and (:available is null or r.available = :available)
              and (:startDate is null or not exists (
                  select 1 from RoomReservation b where b.room = r and b.released = false
                  and b.startDate < :endDate and b.endDate > :startDate))
            """)
    Page<Room> findRooms(
            Long hotelId,
            Boolean available,
            LocalDate startDate,
            LocalDate endDate,
            Pageable pageable);
}
