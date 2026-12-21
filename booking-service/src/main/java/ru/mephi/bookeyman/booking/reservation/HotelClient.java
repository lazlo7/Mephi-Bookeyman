package ru.mephi.bookeyman.booking.reservation;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.TokenService;

@Component
public class HotelClient {
    public record Room(long id) {}

    public record PageInfo(int totalPages) {}

    public record Recommendations(List<Room> content, PageInfo page) {}

    private record Confirmation(UUID bookingId, LocalDate startDate, LocalDate endDate) {}

    private record Release(UUID bookingId) {}

    private final RestClient client;
    private final TokenService tokens;

    public HotelClient(@LoadBalanced RestClient.Builder builder, TokenService tokens) {
        this.client = builder.build();
        this.tokens = tokens;
    }

    public Recommendations recommend(CreateBooking request, String userToken, int page) {
        return call(
                () -> {
                    var result =
                            client.get()
                                    .uri(
                                            uri ->
                                                    uri.path("/api/rooms/recommend")
                                                            .queryParamIfPresent(
                                                                    "hotelId",
                                                                    Optional.ofNullable(
                                                                            request.hotelId()))
                                                            .queryParam(
                                                                    "startDate",
                                                                    request.startDate())
                                                            .queryParam(
                                                                    "endDate", request.endDate())
                                                            .queryParam("page", page)
                                                            .queryParam("size", 100)
                                                            .build())
                                    .headers(headers -> headers.setBearerAuth(userToken))
                                    .retrieve()
                                    .body(Recommendations.class);
                    if (result == null || result.content() == null || result.page() == null) {
                        throw new RestClientException("Invalid room recommendations");
                    }
                    return result;
                });
    }

    public boolean confirm(BookingResponse booking) {
        return call(
                () -> {
                    try {
                        client.post()
                                .uri("/api/rooms/{id}/confirm-availability", booking.roomId())
                                .headers(
                                        headers ->
                                                headers.setBearerAuth(tokens.issueServiceToken()))
                                .body(
                                        new Confirmation(
                                                booking.id(),
                                                booking.startDate(),
                                                booking.endDate()))
                                .retrieve()
                                .toBodilessEntity();
                        return true;
                    } catch (HttpClientErrorException.Conflict ex) {
                        return false;
                    } catch (HttpClientErrorException.NotFound ex) {
                        throw new ResponseStatusException(
                                HttpStatus.NOT_FOUND, "Room not found", ex);
                    }
                });
    }

    public void release(BookingResponse booking) {
        call(
                () ->
                        client.post()
                                .uri("/api/rooms/{id}/release", booking.roomId())
                                .headers(
                                        headers ->
                                                headers.setBearerAuth(tokens.issueServiceToken()))
                                .body(new Release(booking.id()))
                                .retrieve()
                                .toBodilessEntity());
    }

    private <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException | IllegalStateException ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable", ex);
        }
    }
}
