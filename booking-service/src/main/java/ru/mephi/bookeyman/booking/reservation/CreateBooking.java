package ru.mephi.bookeyman.booking.reservation;

import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record CreateBooking(
        boolean autoSelect,
        Long roomId,
        Long hotelId,
        @NotNull LocalDate startDate,
        @NotNull LocalDate endDate) {
    void validate() {
        if (startDate.isBefore(LocalDate.now())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Check-in date is in the past");
        }
        if (!startDate.isBefore(endDate)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Expected startDate before endDate");
        }
        if (!autoSelect && (roomId == null || roomId <= 0)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "A positive roomId is required");
        }
        if (autoSelect && hotelId != null && hotelId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid hotelId");
        }
    }
}
