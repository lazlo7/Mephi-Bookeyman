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
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        confirm(1).andRespond(withException(new SocketTimeoutException()));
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
        confirm(1).andRespond(withStatus(SERVICE_UNAVAILABLE));
        release().andRespond(withStatus(SERVICE_UNAVAILABLE));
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
