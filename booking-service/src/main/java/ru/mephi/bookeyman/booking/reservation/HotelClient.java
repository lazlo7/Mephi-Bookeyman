package ru.mephi.bookeyman.booking.reservation;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.TokenService;
import ru.mephi.bookeyman.common.Correlation;

@Component
public class HotelClient {
    public record Room(long id, long hotelId, String number, boolean available, long timesBooked) {}

    public record PageInfo(int number, int size, long totalElements, int totalPages) {}

    public record Recommendations(List<Room> content, PageInfo page) {}

    private record Confirmation(UUID bookingId, LocalDate startDate, LocalDate endDate) {}

    private record Release(UUID bookingId) {}

    private final RestClient client;
    private final TokenService tokens;
    private final HotelCalls requests = new HotelCalls("hotel");
    private final HotelCalls releases = new HotelCalls("release");

    public HotelClient(@LoadBalanced RestClient.Builder builder, TokenService tokens) {
        this.client =
                builder.defaultRequest(request -> request.headers(HotelClient::propagateIds))
                        .build();
        this.tokens = tokens;
    }

    public Recommendations recommend(CreateBooking request, String userToken, int page, int size) {
        return requests.call(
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
                                                            .queryParam("size", size)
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
        return requests.call(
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
        releases.call(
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

    private static void propagateIds(HttpHeaders headers) {
        headers.set(Correlation.REQUEST_HEADER, MDC.get("requestId"));
        headers.set(Correlation.TRACE_HEADER, MDC.get("traceId"));
        String bookingId = MDC.get("bookingId");
        if (bookingId != null) headers.set(Correlation.BOOKING_HEADER, bookingId);
    }
}
