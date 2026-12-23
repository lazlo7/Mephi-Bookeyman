package ru.mephi.bookeyman.booking.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;
import ru.mephi.bookeyman.booking.user.Role;
import ru.mephi.bookeyman.booking.user.TokenService;
import ru.mephi.bookeyman.booking.user.UserRepository;
import ru.mephi.bookeyman.booking.user.UserService;

@SpringBootTest(
        properties = {
            "eureka.client.enabled=false",
            "spring.datasource.url=jdbc:h2:mem:booking-test",
            "JWT_SECRET=MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI="
        })
@AutoConfigureMockMvc
class BookingApiTest {
    private static final String ROOMS = "http://hotel-service/api/rooms";
    private static final LocalDate START = LocalDate.now().plusDays(5);
    private static final LocalDate END = START.plusDays(2);
    private static final CreateBooking MANUAL = new CreateBooking(false, 1L, null, START, END);
    private static final CreateBooking AUTO = new CreateBooking(true, 99L, 2L, START, END);

    @TestConfiguration(proxyBeanMethods = false)
    static class HotelStub {
        private final RestClient.Builder builder =
                RestClient.builder().baseUrl("http://hotel-service");
        private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        @Bean
        MockRestServiceServer server() {
            return server;
        }

        @Bean
        @Primary
        HotelClient stubClient(TokenService tokens) {
            return new HotelClient(builder, tokens);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired MockRestServiceServer hotel;
    @Autowired ObjectMapper json;
    @Autowired BookingRepository bookings;
    @Autowired UserRepository users;
    @Autowired UserService accounts;
    @Autowired TokenService tokens;
    @Autowired ReleaseRecovery recovery;
    @Autowired BookingStore store;
    private String user;
    private UUID userId;

    @BeforeEach
    void setUp() {
        hotel.reset();
        bookings.deleteAllInBatch();
        users.deleteAllInBatch();
        var account = accounts.create("guest", "password-1", Role.USER);
        userId = account.getId();
        user = "Bearer " + tokens.issue(account).token();
    }

    @AfterEach
    void verifyRequests() {
        hotel.verify();
    }

    @Test
    void pendingIsCommittedBeforeConfirmationAndCancellationReleasesOnce() throws Exception {
        confirm(1)
                .andExpect(
                        request -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            assertThat(onlyBooking().status()).isEqualTo(BookingStatus.PENDING);
                        })
                .andRespond(withNoContent());
        release()
                .andExpect(
                        request -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CANCELLED);
                        })
                .andRespond(withNoContent());

        create(MANUAL)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        UUID id = onlyBooking().id();
        mvc.perform(get("/booking/{id}", id).header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value(1));
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/booking/{id}", id).header(AUTHORIZATION, user))
                    .andExpect(status().isNoContent());
        }
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void bookingDocsExposeAuthenticationAndIdempotencyHeader() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.paths['/user/auth'].post.security").doesNotExist())
                .andExpect(jsonPath("$.paths['/booking'].post.security[0].bearerAuth").isArray())
                .andExpect(
                        jsonPath(
                                "$.paths['/booking'].post.parameters[*].name",
                                org.hamcrest.Matchers.contains("X-Request-Id")))
                .andExpect(jsonPath("$.paths['/booking'].post.responses['201']").exists());
    }

    @Test
    void recommendationsPreserveHotelOrderAndDoNotCreateABooking() throws Exception {
        recommendations(0)
                .andRespond(
                        withSuccess(
                                """
                {"content":[{"id":7,"hotelId":2,"number":"101","available":true,"timesBooked":0},
                            {"id":5,"hotelId":2,"number":"105","available":true,"timesBooked":3}],
                 "page":{"size":100,"number":0,"totalElements":2,"totalPages":1}}
                """,
                                APPLICATION_JSON));
        mvc.perform(
                        get("/booking/recommend")
                                .header(AUTHORIZATION, user)
                                .param("hotelId", "2")
                                .param("startDate", START.toString())
                                .param("endDate", END.toString())
                                .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(7))
                .andExpect(jsonPath("$.content[1].timesBooked").value(3))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(
                        get("/booking/recommend")
                                .header(AUTHORIZATION, user)
                                .param("startDate", END.toString())
                                .param("endDate", START.toString()))
                .andExpect(status().isBadRequest());
        assertThat(bookings.count()).isZero();
    }

    @Test
    void automaticSelectionIgnoresRoomIdAndAdvancesAfterConflicts() throws Exception {
        recommendations(0)
                .andRespond(
                        withSuccess(
                                """
                {"content":[{"id":2},{"id":3}],"page":{"totalPages":2}}
                """,
                                APPLICATION_JSON));
        confirm(2).andRespond(withStatus(CONFLICT));
        confirm(3).andRespond(withStatus(NOT_FOUND));
        recommendations(1)
                .andRespond(
                        withSuccess(
                                """
                {"content":[{"id":4}],"page":{"totalPages":2}}
                """,
                                APPLICATION_JSON));
        confirm(4).andRespond(withNoContent());

        create(AUTO).andExpect(status().isCreated()).andExpect(jsonPath("$.roomId").value(4));
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void emptyRecommendationsCancelWithoutReleasingAnUnassignedRoom() throws Exception {
        recommendations(0)
                .andRespond(
                        withSuccess(
                                """
                {"content":[],"page":{"totalPages":0}}
                """,
                                APPLICATION_JSON));
        create(AUTO).andExpect(status().isConflict());
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(onlyBooking().roomId()).isNull();
    }

    @Test
    void explicitConflictCancelsWithoutReleasingAnotherBooking() throws Exception {
        confirm(1).andRespond(withStatus(CONFLICT));
        create(MANUAL).andExpect(status().isConflict());
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void lostConfirmationResponseTriggersCompensationForSameBooking() throws Exception {
        for (int i = 0; i < 3; i++) {
            confirm(1).andRespond(withException(new SocketTimeoutException()));
        }
        release()
                .andExpect(
                        request ->
                                org.springframework.test.web.client.match.MockRestRequestMatchers
                                        .jsonPath("$.bookingId")
                                        .value(onlyBooking().id().toString())
                                        .match(request))
                .andRespond(withNoContent());
        create(MANUAL).andExpect(status().isServiceUnavailable());
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void failedCompensationCanBeRetriedByCancellingAgain() throws Exception {
        for (int i = 0; i < 3; i++) confirm(1).andRespond(withStatus(SERVICE_UNAVAILABLE));
        for (int i = 0; i < 3; i++) release().andRespond(withStatus(SERVICE_UNAVAILABLE));
        release().andRespond(withNoContent());
        create(MANUAL).andExpect(status().isServiceUnavailable());
        var failed = bookings.findAll().getFirst();
        assertThat(failed.needsRelease()).isTrue();
        mvc.perform(delete("/booking/{id}", failed.response().id()).header(AUTHORIZATION, user))
                .andExpect(status().isNoContent());
        assertThat(bookings.findAll().getFirst().needsRelease()).isFalse();
    }

    @Test
    void historyIsPaginatedAndOtherUsersCannotReadOrCancel() throws Exception {
        confirm(1).andRespond(withNoContent());
        confirm(1).andRespond(withStatus(CONFLICT));
        create(MANUAL).andExpect(status().isCreated());
        UUID id = onlyBooking().id();
        create(MANUAL).andExpect(status().isConflict());
        mvc.perform(get("/bookings?size=1").header(AUTHORIZATION, user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));

        String other = token("other", Role.USER);
        mvc.perform(get("/bookings").header(AUTHORIZATION, other))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        mvc.perform(get("/booking/{id}", id).header(AUTHORIZATION, other))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/booking/{id}", id).header(AUTHORIZATION, other))
                .andExpect(status().isNotFound());
        String admin = token("manager", Role.ADMIN);
        mvc.perform(get("/bookings").header(AUTHORIZATION, admin))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/user").param("id", userId.toString()).header(AUTHORIZATION, admin))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidDatesRoomAndPageDoNotCallHotel() throws Exception {
        create(new CreateBooking(false, null, null, START, END)).andExpect(status().isBadRequest());
        create(new CreateBooking(false, 1L, null, END, END)).andExpect(status().isBadRequest());
        create(new CreateBooking(false, 1L, null, LocalDate.now().minusDays(1), END))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/bookings?size=0").header(AUTHORIZATION, user))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/bookings")).andExpect(status().isUnauthorized());
        assertThat(bookings.count()).isZero();
    }

    @Test
    void replaysUseOriginalInputsAndNeverCreateAnotherBooking() throws Exception {
        recommendations(0)
                .andRespond(
                        withSuccess(
                                """
                {"content":[{"id":7}],"page":{"totalPages":1}}
                """,
                                APPLICATION_JSON));
        confirm(7).andRespond(withNoContent());
        create(AUTO, "auto-1").andExpect(status().isCreated());
        var id = onlyBooking().id();
        create(new CreateBooking(true, null, 2L, START, END), "auto-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.roomId").value(7));
        create(new CreateBooking(true, null, 3L, START, END), "auto-1")
                .andExpect(status().isConflict());
        create(MANUAL, "auto-1").andExpect(status().isConflict());
        assertThat(bookings.count()).isOne();
    }

    @Test
    void sameRequestIdIsIndependentForDifferentUsers() throws Exception {
        confirm(1).andRespond(withNoContent());
        confirm(1).andRespond(withStatus(CONFLICT));
        create(MANUAL, "key").andExpect(status().isCreated());
        user = token("second", Role.USER);
        create(MANUAL, "key").andExpect(status().isConflict());
        create(MANUAL, "key")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(bookings.count()).isEqualTo(2);
    }

    @Test
    void simultaneousRequestsShareOnePendingBookingAndOneHotelCall() throws Exception {
        var hotelCalled = new CountDownLatch(1);
        var unblock = new CountDownLatch(1);
        confirm(1)
                .andRespond(
                        request -> {
                            hotelCalled.countDown();
                            try {
                                assertThat(unblock.await(10, TimeUnit.SECONDS)).isTrue();
                            } catch (InterruptedException ex) {
                                Thread.currentThread().interrupt();
                                throw new AssertionError(ex);
                            }
                            return withNoContent().createResponse(request);
                        });
        try (var pool = Executors.newFixedThreadPool(8)) {
            var results = new ExecutorCompletionService<MvcResult>(pool);
            for (int i = 0; i < 8; i++) {
                results.submit(() -> create(MANUAL, "concurrent").andReturn());
            }
            try {
                assertThat(hotelCalled.await(5, TimeUnit.SECONDS)).isTrue();
                String id = onlyBooking().id().toString();
                for (int i = 0; i < 7; i++) {
                    var response = results.poll(5, TimeUnit.SECONDS).get().getResponse();
                    assertThat(response.getStatus()).isEqualTo(202);
                    assertThat(json.readTree(response.getContentAsByteArray()).get("id").asText())
                            .isEqualTo(id);
                }
            } finally {
                unblock.countDown();
            }
            assertThat(results.poll(5, TimeUnit.SECONDS).get().getResponse().getStatus())
                    .isEqualTo(201);
        }
        assertThat(onlyBooking().status()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void transientFailuresKeepRequestTraceAndBookingIds() throws Exception {
        for (int i = 0; i < 3; i++) {
            var call =
                    confirm(1)
                            .andExpect(header("X-Request-Id", "request-1"))
                            .andExpect(header("X-Trace-Id", "trace-1"))
                            .andExpect(
                                    req ->
                                            assertThat(req.getHeaders().getFirst("X-Booking-Id"))
                                                    .isEqualTo(onlyBooking().id().toString()));
            if (i == 0) call.andRespond(withException(new SocketTimeoutException()));
            if (i == 1) call.andRespond(withStatus(SERVICE_UNAVAILABLE));
            if (i == 2) call.andRespond(withNoContent());
        }
        var response =
                create(MANUAL, "request-1")
                        .andExpect(status().isCreated())
                        .andReturn()
                        .getResponse();
        assertThat(response.getHeader("X-Trace-Id")).isEqualTo("trace-1");
        assertThat(response.getHeader("X-Request-Id")).isEqualTo("request-1");
        assertThat(MDC.get("bookingId")).isNull();
        assertThat(MDC.get("traceId")).isNull();
        assertThat(MDC.get("requestId")).isNull();
        create(MANUAL, "invalid id").andExpect(status().isBadRequest());
        assertThat(bookings.count()).isOne();
    }

    @Test
    void backgroundReleaseRestoresCorrelationAndStopsAfterSuccess() throws Exception {
        confirm(1).andRespond(withNoContent());
        for (int i = 0; i < 3; i++) release().andRespond(withStatus(SERVICE_UNAVAILABLE));
        release()
                .andExpect(header("X-Request-Id", "recovery"))
                .andExpect(header("X-Trace-Id", "trace-1"))
                .andRespond(withNoContent());
        create(MANUAL, "recovery").andExpect(status().isCreated());
        mvc.perform(delete("/booking/{id}", onlyBooking().id()).header(AUTHORIZATION, user))
                .andExpect(status().isServiceUnavailable());
        assertThat(bookings.findAll().getFirst().needsRelease()).isTrue();
        recovery.recoverDue(Instant.now().plusSeconds(60));
        assertThat(bookings.findAll().getFirst().needsRelease()).isFalse();
        recovery.recoverDue(Instant.now().plusSeconds(120));
    }

    @Test
    void permanentReleaseRejectionDoesNotRunInBackground() throws Exception {
        confirm(1).andRespond(withNoContent());
        release().andRespond(withStatus(CONFLICT));
        create(MANUAL).andExpect(status().isCreated());
        mvc.perform(delete("/booking/{id}", onlyBooking().id()).header(AUTHORIZATION, user))
                .andExpect(status().isServiceUnavailable());
        recovery.recoverDue(Instant.now().plusSeconds(120));
        assertThat(bookings.findAll().getFirst().needsRelease()).isTrue();
    }

    @Test
    void recoveryClaimsAreSpacedAndBounded() throws Exception {
        confirm(1).andRespond(withNoContent());
        create(MANUAL).andExpect(status().isCreated());
        store.cancel(onlyBooking().id(), userId);
        var now = Instant.now();
        assertThat(store.claimReleases(now)).isEmpty();
        for (int attempt = 1; attempt <= 3; attempt++) {
            var later = now.plusSeconds(attempt * 60L);
            assertThat(store.claimReleases(later)).hasSize(1);
            assertThat(store.claimReleases(later)).isEmpty();
        }
        assertThat(store.claimReleases(now.plusSeconds(600))).isEmpty();
        assertThat(bookings.findAll().getFirst().needsRelease()).isTrue();
    }

    private ResultActions create(CreateBooking request, String key) throws Exception {
        return mvc.perform(
                post("/booking")
                        .header(AUTHORIZATION, user)
                        .header("X-Request-Id", key)
                        .header("X-Trace-Id", "trace-1")
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(request)));
    }

    private String token(String name, Role role) {
        return "Bearer " + tokens.issue(accounts.create(name, "password-2", role)).token();
    }

    private BookingResponse onlyBooking() {
        var all = bookings.findAll();
        assertThat(all).hasSize(1);
        return all.getFirst().response();
    }

    private ResultActions create(CreateBooking request) throws Exception {
        return mvc.perform(
                post("/booking")
                        .header(AUTHORIZATION, user)
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsBytes(request)));
    }

    private ResponseActions confirm(long roomId) {
        return hotel.expect(requestTo(ROOMS + "/" + roomId + "/confirm-availability"))
                .andExpect(method(HttpMethod.POST));
    }

    private ResponseActions release() {
        return hotel.expect(requestTo(ROOMS + "/1/release")).andExpect(method(HttpMethod.POST));
    }

    private ResponseActions recommendations(int page) {
        return hotel.expect(
                        requestTo(
                                ROOMS
                                        + "/recommend?hotelId=2&startDate="
                                        + START
                                        + "&endDate="
                                        + END
                                        + "&page="
                                        + page
                                        + "&size=100"))
                .andExpect(header(AUTHORIZATION, user));
    }
}
