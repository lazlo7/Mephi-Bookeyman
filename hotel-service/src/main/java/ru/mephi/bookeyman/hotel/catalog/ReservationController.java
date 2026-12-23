package ru.mephi.bookeyman.hotel.catalog;

import io.swagger.v3.oas.annotations.Hidden;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/api/rooms/{id}")
@PreAuthorize("hasRole('INTERNAL') and authentication.name == 'booking-service'")
public class ReservationController {
    public record Confirmation(@NotNull UUID bookingId, LocalDate startDate, LocalDate endDate) {}

    public record Release(@NotNull UUID bookingId) {}

    private final ReservationService reservations;

    public ReservationController(ReservationService reservations) {
        this.reservations = reservations;
    }

    @PostMapping("/confirm-availability")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable long id, @Valid @RequestBody Confirmation request) {
        reservations.confirm(
                id, request.bookingId(), new StayDates(request.startDate(), request.endDate()));
    }

    @PostMapping("/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable long id, @Valid @RequestBody Release request) {
        reservations.release(id, request.bookingId());
    }
}
