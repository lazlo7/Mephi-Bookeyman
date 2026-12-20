package ru.mephi.bookeyman.hotel.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import ru.mephi.bookeyman.hotel.catalog.ReservationController.Confirmation;
import ru.mephi.bookeyman.hotel.catalog.ReservationController.Release;

class ReservationApiTest extends HotelApiTest {
    private static final String INTERNAL = bearer("INTERNAL");
    private static final LocalDate START = LocalDate.now().plusDays(10);
    private final UUID bookingId = UUID.randomUUID();
    private Hotel hotel;
    private long roomId;

    @BeforeEach
    void prepareRoom() {
        hotel = hotels.save(new Hotel("Park", "East"));
        roomId = addRoom("101", true);
    }

    @Test
    void confirmationAndReleaseAreIdempotent() throws Exception {
        for (int i = 0; i < 2; i++) {
            confirm(roomId, bookingId, 0, 3).andExpect(status().isNoContent());
        }
        assertThat(reservations.count()).isEqualTo(1);
        assertThat(counter()).isOne();
        confirm(roomId, bookingId, 0, 4).andExpect(status().isConflict());
        long other = addRoom("102", true);
        confirm(other, bookingId, 0, 3).andExpect(status().isConflict());
        release(other, bookingId).andExpect(status().isConflict());
        send(ADMIN, delete(ROOMS + "/{id}", roomId)).andExpect(status().isConflict());

        release(roomId, bookingId).andExpect(status().isNoContent());
        release(roomId, bookingId).andExpect(status().isNoContent());
        assertThat(counter()).isZero();
        confirm(roomId, bookingId, 0, 3).andExpect(status().isConflict());
        confirm(roomId, UUID.randomUUID(), 0, 3).andExpect(status().isNoContent());
        assertThat(counter()).isOne();
    }

    @Test
    void releaseBeforeConfirmationPreventsLateReservation() throws Exception {
        release(roomId, bookingId).andExpect(status().isNoContent());
        confirm(roomId, bookingId, 0, 2).andExpect(status().isConflict());
        assertThat(counter()).isZero();
        send(ADMIN, delete(ROOMS + "/{id}", roomId)).andExpect(status().isNoContent());
    }

    @Test
    void overlappingStaysConflictButAdjacentStaysAreAllowed() throws Exception {
        confirm(roomId, bookingId, 0, 3).andExpect(status().isNoContent());
        confirm(roomId, UUID.randomUUID(), 1, 2).andExpect(status().isConflict());
        confirm(roomId, UUID.randomUUID(), -1, 4).andExpect(status().isConflict());
        confirm(roomId, UUID.randomUUID(), 2, 5).andExpect(status().isConflict());
        confirm(roomId, UUID.randomUUID(), -3, 0).andExpect(status().isNoContent());
        confirm(roomId, UUID.randomUUID(), 3, 5).andExpect(status().isNoContent());
        assertThat(counter()).isEqualTo(3);
    }

    @Test
    void recommendationUsesSameFreeRoomsAndOrdersByCounterThenId() throws Exception {
        long second = addRoom("102", true);
        long third = addRoom("103", true);
        long closed = addRoom("104", false);
        confirm(closed, UUID.randomUUID(), 0, 3).andExpect(status().isConflict());
        confirm(roomId, bookingId, 0, 3).andExpect(status().isNoContent());
        send(USER, period(ROOMS, 2, 4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(second));
        send(USER, period(ROOMS + "/recommend", 2, 4))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[1].id").value(third));
        send(USER, period(ROOMS + "/recommend", 3, 6))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(second))
                .andExpect(jsonPath("$.content[1].id").value(third))
                .andExpect(jsonPath("$.content[2].id").value(roomId));
    }

    @Test
    void statisticsClipStaysToPeriodAndExcludeReleasedBookings() throws Exception {
        addRoom("102", false);
        confirm(roomId, UUID.randomUUID(), -3, 1).andExpect(status().isNoContent());
        confirm(roomId, bookingId, 1, 2).andExpect(status().isNoContent());
        confirm(roomId, UUID.randomUUID(), 4, 8).andExpect(status().isNoContent());
        confirm(roomId, UUID.randomUUID(), 10, 11).andExpect(status().isNoContent());
        release(roomId, bookingId).andExpect(status().isNoContent());

        send(USER, period(ROOMS + "/statistics", 0, 6)).andExpect(status().isForbidden());
        send(ADMIN, period(ROOMS + "/statistics", 0, 6))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bookings").value(2))
                .andExpect(jsonPath("$.content[0].timesBooked").value(3))
                .andExpect(jsonPath("$.content[0].occupiedNights").value(3))
                .andExpect(jsonPath("$.content[0].occupancyPercent").value(50.0))
                .andExpect(jsonPath("$.content[1].occupancyPercent").value(0.0));
    }

    @Test
    void internalOperationsRequireServiceIdentityAndRejectInvalidDates() throws Exception {
        for (String token : new String[] {ADMIN, USER}) {
            send(token, confirmation(roomId, bookingId, 0, 1)).andExpect(status().isForbidden());
            send(token, releaseRequest(roomId, bookingId)).andExpect(status().isForbidden());
        }
        mvc.perform(confirmation(roomId, bookingId, 0, 1)).andExpect(status().isUnauthorized());
        send(INTERNAL, get(ROOMS)).andExpect(status().isForbidden());
        confirm(roomId, bookingId, 1, 1).andExpect(status().isBadRequest());
        confirm(roomId, bookingId, 2, 1).andExpect(status().isBadRequest());
        confirm(roomId, null, 0, 1).andExpect(status().isBadRequest());
        confirm(99999, bookingId, 0, 1).andExpect(status().isNotFound());
        send(USER, get(ROOMS).param("startDate", START.toString()))
                .andExpect(status().isBadRequest());
        send(USER, period(ROOMS + "/recommend", 2, 1)).andExpect(status().isBadRequest());
        send(ADMIN, get(ROOMS + "/statistics")).andExpect(status().isBadRequest());
        assertThat(reservations.count()).isZero();
    }

    @Test
    void onlyOneConcurrentBookingWins() throws Exception {
        var statuses = concurrentConfirmations(false);
        assertThat(statuses).containsOnly(204, 409).containsOnlyOnce(204);
    }

    @Test
    void concurrentRedeliveryConfirmsExactlyOnce() throws Exception {
        assertThat(concurrentConfirmations(true)).containsOnly(204);
    }

    private List<Integer> concurrentConfirmations(boolean sameId) throws Exception {
        int count = 8;
        var start = new CyclicBarrier(count);
        var results = new ArrayList<Integer>();
        try (var pool = Executors.newFixedThreadPool(count)) {
            var requests = new ArrayList<Future<Integer>>();
            for (int i = 0; i < count; i++) {
                requests.add(
                        pool.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    return confirm(
                                                    roomId,
                                                    sameId ? bookingId : UUID.randomUUID(),
                                                    0,
                                                    2)
                                            .andReturn()
                                            .getResponse()
                                            .getStatus();
                                }));
            }
            for (var request : requests) results.add(request.get(15, TimeUnit.SECONDS));
        }
        assertThat(reservations.count()).isOne();
        assertThat(counter()).isOne();
        return results;
    }

    private long addRoom(String number, boolean available) {
        return rooms.save(new Room(hotel, number, available)).getId();
    }

    private long counter() {
        return rooms.findById(roomId).orElseThrow().getTimesBooked();
    }

    private MockHttpServletRequestBuilder period(String path, int from, int to) {
        return get(path)
                .param("startDate", START.plusDays(from).toString())
                .param("endDate", START.plusDays(to).toString());
    }

    private ResultActions confirm(long id, UUID booking, int from, int to) throws Exception {
        return send(INTERNAL, confirmation(id, booking, from, to));
    }

    private MockHttpServletRequestBuilder confirmation(long id, UUID booking, int from, int to)
            throws Exception {
        var body = new Confirmation(booking, START.plusDays(from), START.plusDays(to));
        return post(ROOMS + "/{id}/confirm-availability", id)
                .contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(body));
    }

    private ResultActions release(long id, UUID booking) throws Exception {
        return send(INTERNAL, releaseRequest(id, booking));
    }

    private MockHttpServletRequestBuilder releaseRequest(long id, UUID booking) throws Exception {
        return post(ROOMS + "/{id}/release", id)
                .contentType(APPLICATION_JSON)
                .content(json.writeValueAsBytes(new Release(booking)));
    }
}
