package ru.mephi.bookeyman.hotel.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HotelRepository extends JpaRepository<Hotel, Long> {
    Page<Hotel> findByNameContainingIgnoreCaseAndAddressContainingIgnoreCase(
            String name, String address, Pageable pageable);
}
