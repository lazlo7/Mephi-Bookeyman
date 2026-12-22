package ru.mephi.bookeyman.booking.reservation;

import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.common.Correlation;

@RestController
@PreAuthorize("hasRole('USER')")
public class BookingController {
    private final BookingService service;
    private final BookingStore store;

    public BookingController(BookingService service, BookingStore store) {
        this.service = service;
        this.store = store;
    }

    @PostMapping("/booking")
    public ResponseEntity<BookingResponse> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateBooking request,
            @RequestAttribute Correlation correlation) {
        var result =
                service.create(
                        UUID.fromString(jwt.getSubject()),
                        jwt.getTokenValue(),
                        request,
                        correlation);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        if (result.booking().status() == BookingStatus.PENDING) status = HttpStatus.ACCEPTED;
        return ResponseEntity.status(status).body(result.booking());
    }

    @GetMapping("/bookings")
    public PagedModel<BookingResponse> history(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size");
        }
        var paging = PageRequest.of(page, size, Sort.by("createdAt", "id").descending());
        return new PagedModel<>(store.history(UUID.fromString(jwt.getSubject()), paging));
    }

    @GetMapping("/booking/{id}")
    public BookingResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return store.get(id, UUID.fromString(jwt.getSubject()));
    }

    @DeleteMapping("/booking/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        service.cancel(id, UUID.fromString(jwt.getSubject()));
    }
}
