package ru.mephi.bookeyman.booking.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

class HotelCallsTest {
    @Test
    void opensAfterRepeatedFailuresAndShortCircuitsFurtherCalls() {
        var policy = new HotelCalls("test");
        var attempts = new AtomicInteger();
        for (int i = 0; i < 5; i++) {
            assertThatThrownBy(
                            () ->
                                    policy.call(
                                            () -> {
                                                attempts.incrementAndGet();
                                                throw new ResourceAccessException("timeout");
                                            }))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasCauseInstanceOf(ResourceAccessException.class);
        }
        assertThat(attempts.get()).isEqualTo(15);
        assertThatThrownBy(() -> policy.call(attempts::incrementAndGet))
                .hasCauseInstanceOf(CallNotPermittedException.class);
        assertThat(attempts.get()).isEqualTo(15);
    }

    @Test
    void permissionFailuresAreNotRetriedOrCountedAsOutages() {
        var policy = new HotelCalls("test");
        var attempts = new AtomicInteger();
        for (int i = 0; i < 6; i++) {
            assertThatThrownBy(
                            () ->
                                    policy.call(
                                            () -> {
                                                attempts.incrementAndGet();
                                                throw new HttpClientErrorException(
                                                        HttpStatus.FORBIDDEN);
                                            }))
                    .hasCauseInstanceOf(HttpClientErrorException.class);
        }
        assertThat(attempts.get()).isEqualTo(6);
    }
}
