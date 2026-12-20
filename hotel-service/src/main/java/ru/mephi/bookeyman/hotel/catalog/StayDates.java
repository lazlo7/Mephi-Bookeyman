package ru.mephi.bookeyman.hotel.catalog;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record StayDates(LocalDate startDate, LocalDate endDate) {
    void validate() {
        if (startDate == null || endDate == null || !startDate.isBefore(endDate)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Expected startDate before endDate");
        }
    }

    long nights() {
        return ChronoUnit.DAYS.between(startDate, endDate);
    }
}
