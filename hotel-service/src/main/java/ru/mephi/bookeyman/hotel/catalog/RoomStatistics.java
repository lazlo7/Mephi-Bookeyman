package ru.mephi.bookeyman.hotel.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public record RoomStatistics(
        long roomId,
        long hotelId,
        String number,
        long timesBooked,
        int bookings,
        long occupiedNights,
        BigDecimal occupancyPercent) {
    static RoomStatistics from(Room room, List<RoomReservation> bookings, StayDates period) {
        long nights = bookings.stream().mapToLong(b -> b.nightsWithin(period)).sum();
        BigDecimal percent =
                BigDecimal.valueOf(nights * 100)
                        .divide(BigDecimal.valueOf(period.nights()), 2, RoundingMode.HALF_UP);
        return new RoomStatistics(
                room.getId(),
                room.getHotel().getId(),
                room.getNumber(),
                room.getTimesBooked(),
                bookings.size(),
                nights,
                percent);
    }
}
