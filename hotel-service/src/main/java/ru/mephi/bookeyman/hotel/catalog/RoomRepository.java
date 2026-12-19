package ru.mephi.bookeyman.hotel.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface RoomRepository extends JpaRepository<Room, Long> {
    @Query(
            """
            select r from Room r
            where (:hotelId is null or r.hotel.id = :hotelId)
              and r.available = :available
            """)
    Page<Room> findRooms(Long hotelId, boolean available, Pageable pageable);
}
