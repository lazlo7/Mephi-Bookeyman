package ru.mephi.bookeyman.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.reactive.server.WebTestClient;
import ru.mephi.bookeyman.common.Correlation;

@Tag("demo")
class DemoBookingTest {
    private final WebTestClient client =
            WebTestClient.bindToServer()
                    .baseUrl("http://127.0.0.1:8080/api")
                    .responseTimeout(Duration.ofSeconds(30))
                    .build();

    private String admin;
    private Long hotelId;
    private Long roomId;

    @BeforeEach
    void createTestRoom() {
        admin = login("admin", "demo-admin");
        hotelId =
                create("/hotels", Map.of("name", "Тест " + UUID.randomUUID(), "address", "Москва"));
        roomId = create("/rooms", Map.of("hotelId", hotelId, "number", "101"));
    }

    @AfterEach
    void deleteTestRoom() {
        if (roomId != null) delete("/rooms/{id}", roomId);
        if (hotelId != null) delete("/hotels/{id}", hotelId);
    }

    private long create(String path, Map<String, ?> request) {
        return client.post()
                .uri(path)
                .header(AUTHORIZATION, admin)
                .bodyValue(request)
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(JsonNode.class)
                .returnResult()
                .getResponseBody()
                .required("id")
                .asLong();
    }

    private void delete(String path, long id) {
        client.delete()
                .uri(path, id)
                .header(AUTHORIZATION, admin)
                .exchange()
                .expectStatus()
                .isNoContent();
    }

    private String login(String username, String password) {
        return "Bearer "
                + client.post()
                        .uri("/users/auth")
                        .bodyValue(Map.of("username", username, "password", password))
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody(JsonNode.class)
                        .returnResult()
                        .getResponseBody()
                        .required("token")
                        .asText();
    }

    @Test
    void bookReplayDetectConflictAndRelease() {
        String bearer = login("user", "demo-user");
        String requestId = UUID.randomUUID().toString();
        LocalDate start = LocalDate.now().plusDays(14);
        LocalDate end = start.plusDays(2);
        var request =
                Map.of(
                        "autoSelect",
                        true,
                        "hotelId",
                        hotelId,
                        "startDate",
                        start.toString(),
                        "endDate",
                        end.toString());
        var booking =
                client.post()
                        .uri("/bookings")
                        .header(AUTHORIZATION, bearer)
                        .header(Correlation.REQUEST_HEADER, requestId)
                        .bodyValue(request)
                        .exchange()
                        .expectStatus()
                        .isCreated()
                        .expectBody(JsonNode.class)
                        .returnResult()
                        .getResponseBody();
        String id = booking.required("id").asText();
        long room = booking.required("roomId").asLong();
        try {
            assertThat(room).isEqualTo(roomId);
            assertThat(booking.required("status").asText()).isEqualTo("CONFIRMED");
            client.post()
                    .uri("/bookings")
                    .header(AUTHORIZATION, bearer)
                    .header(Correlation.REQUEST_HEADER, requestId)
                    .bodyValue(request)
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectBody()
                    .jsonPath("$.id")
                    .isEqualTo(id);
            client.post()
                    .uri("/bookings")
                    .header(AUTHORIZATION, bearer)
                    .bodyValue(
                            Map.of(
                                    "roomId",
                                    room,
                                    "startDate",
                                    start.toString(),
                                    "endDate",
                                    end.toString()))
                    .exchange()
                    .expectStatus()
                    .isEqualTo(409);
            assertThat(recommendedRooms(bearer, start, end)).doesNotContain(room);
        } finally {
            client.delete()
                    .uri("/bookings/{id}", id)
                    .header(AUTHORIZATION, bearer)
                    .exchange()
                    .expectStatus()
                    .isNoContent();
        }
        client.get()
                .uri("/bookings/{id}", id)
                .header(AUTHORIZATION, bearer)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.status")
                .isEqualTo("CANCELLED");
        assertThat(recommendedRooms(bearer, start, end)).contains(room);
    }

    private List<Long> recommendedRooms(String bearer, LocalDate start, LocalDate end) {
        var result =
                client.get()
                        .uri(
                                "/bookings/recommend?hotelId={hotelId}&startDate={start}&endDate={end}",
                                hotelId,
                                start,
                                end)
                        .header(AUTHORIZATION, bearer)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody(JsonNode.class)
                        .returnResult()
                        .getResponseBody();
        return result.required("content").findValues("id").stream().map(JsonNode::asLong).toList();
    }
}
