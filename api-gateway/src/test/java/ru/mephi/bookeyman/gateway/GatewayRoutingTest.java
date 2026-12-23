package ru.mephi.bookeyman.gateway;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Instant;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;
import ru.mephi.bookeyman.common.Correlation;
import ru.mephi.bookeyman.common.JwtSupport;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "JWT_SECRET=" + GatewayRoutingTest.SECRET})
class GatewayRoutingTest {
    static final String SECRET = "MTIzNDU2Nzg5MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTI=";
    private static final String USER = bearer("USER");
    private static final DisposableServer BOOKING = backend("booking");
    private static final DisposableServer HOTEL = backend("hotel");

    @Autowired WebTestClient client;

    @DynamicPropertySource
    static void discovery(DynamicPropertyRegistry registry) {
        registry.add(
                "spring.cloud.discovery.client.simple.instances.booking-service[0].uri",
                () -> "http://127.0.0.1:" + BOOKING.port());
        registry.add(
                "spring.cloud.discovery.client.simple.instances.hotel-service[0].uri",
                () -> "http://127.0.0.1:" + HOTEL.port());
    }

    @AfterAll
    static void shutdown() {
        BOOKING.disposeNow();
        HOTEL.disposeNow();
    }

    @Test
    void publicPostRoutesAreRewrittenWithoutAuthentication() {
        for (String action : new String[] {"auth", "register"}) {
            client.post()
                    .uri("/api/users/" + action)
                    .exchange()
                    .expectStatus()
                    .isOk()
                    .expectHeader()
                    .exists(Correlation.TRACE_HEADER)
                    .expectHeader()
                    .exists(Correlation.REQUEST_HEADER)
                    .expectBody(String.class)
                    .isEqualTo("booking POST /user/" + action);
        }
    }

    @Test
    void bookingRoutesPreserveQueryParametersAndDistinguishHistoryFromCreation() {
        client.get()
                .uri("/api/bookings?page=2")
                .header(HttpHeaders.AUTHORIZATION, USER)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("booking GET /bookings?page=2");
        client.post()
                .uri("/api/bookings")
                .header(HttpHeaders.AUTHORIZATION, USER)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("booking POST /booking");
        client.delete()
                .uri("/api/bookings/123")
                .header(HttpHeaders.AUTHORIZATION, USER)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("booking DELETE /booking/123");
        client.get()
                .uri("/api/bookings/recommend")
                .header(HttpHeaders.AUTHORIZATION, USER)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(String.class)
                .isEqualTo("booking GET /booking/recommend");
    }

    @Test
    void hotelRouteForwardsJwtAndIdsAndStripsClientBookingId() {
        client.get()
                .uri("/api/rooms/recommend?hotelId=2")
                .header(HttpHeaders.AUTHORIZATION, USER)
                .header(Correlation.TRACE_HEADER, "trace-1")
                .header(Correlation.REQUEST_HEADER, "request-1")
                .header(Correlation.BOOKING_HEADER, "untrusted")
                .exchange()
                .expectStatus()
                .isOk()
                .expectHeader()
                .valueEquals(Correlation.TRACE_HEADER, "trace-1")
                .expectHeader()
                .valueEquals(Correlation.REQUEST_HEADER, "request-1")
                .expectHeader()
                .valueEquals("X-Observed-Trace", "trace-1")
                .expectHeader()
                .valueEquals("X-Observed-Request", "request-1")
                .expectHeader()
                .valueEquals("X-Forwarded-Token-Matches", "true")
                .expectHeader()
                .doesNotExist(Correlation.BOOKING_HEADER)
                .expectBody(String.class)
                .isEqualTo("hotel GET /api/rooms/recommend?hotelId=2");
    }

    @Test
    void rejectsMissingInvalidAndInternalTokensBeforeRouting() {
        client.get()
                .uri("/api/hotels")
                .exchange()
                .expectStatus()
                .isUnauthorized()
                .expectHeader()
                .exists(Correlation.TRACE_HEADER);
        for (String token : new String[] {"Bearer invalid", bearer("INTERNAL")}) {
            client.get()
                    .uri("/api/users")
                    .header(HttpHeaders.AUTHORIZATION, token)
                    .exchange()
                    .expectStatus()
                    .isUnauthorized()
                    .expectBody()
                    .jsonPath("$.status")
                    .isEqualTo(401);
        }
    }

    @Test
    void internalOperationsAreNotRoutedEvenForAdmin() {
        for (String action : new String[] {"confirm-availability", "release"}) {
            client.post()
                    .uri("/api/rooms/1/" + action)
                    .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                    .exchange()
                    .expectStatus()
                    .isNotFound();
        }
    }

    private static DisposableServer backend(String name) {
        return HttpServer.create()
                .host("127.0.0.1")
                .port(0)
                .handle(
                        (request, response) -> {
                            var headers = request.requestHeaders();
                            response.header("Content-Type", "text/plain");
                            response.header(
                                    "X-Observed-Trace", headers.get(Correlation.TRACE_HEADER));
                            response.header(
                                    "X-Observed-Request", headers.get(Correlation.REQUEST_HEADER));
                            response.header(
                                    "X-Forwarded-Token-Matches",
                                    String.valueOf(
                                            USER.equals(headers.get(HttpHeaders.AUTHORIZATION))));
                            if (headers.contains(Correlation.BOOKING_HEADER)) {
                                response.header(
                                        Correlation.BOOKING_HEADER,
                                        headers.get(Correlation.BOOKING_HEADER));
                            }
                            return response.sendString(
                                    Mono.just(name + " " + request.method() + " " + request.uri()));
                        })
                .bindNow();
    }

    private static String bearer(String role) {
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(JwtSupport.key(SECRET)));
        var claims =
                JwtClaimsSet.builder()
                        .issuer(JwtSupport.ISSUER)
                        .subject("test")
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .claim("role", role)
                        .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return "Bearer "
                + encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
