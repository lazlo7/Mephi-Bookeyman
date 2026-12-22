package ru.mephi.bookeyman.booking.reservation;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import java.time.Duration;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

final class HotelCalls {
    private static final Logger log = LoggerFactory.getLogger(HotelCalls.class);
    private final Retry retry;
    private final CircuitBreaker breaker;

    HotelCalls(String name) {
        retry =
                Retry.of(
                        name,
                        RetryConfig.custom()
                                .maxAttempts(3)
                                .intervalFunction(IntervalFunction.ofExponentialBackoff(100L, 2.0))
                                .retryOnException(HotelCalls::transientFailure)
                                .build());
        retry.getEventPublisher()
                .onRetry(
                        event ->
                                log.warn(
                                        "Retrying {} after {} ms",
                                        name,
                                        event.getWaitInterval().toMillis()));
        breaker =
                CircuitBreaker.of(
                        name,
                        CircuitBreakerConfig.custom()
                                .slidingWindowSize(10)
                                .minimumNumberOfCalls(5)
                                .failureRateThreshold(50)
                                .waitDurationInOpenState(Duration.ofSeconds(10))
                                .permittedNumberOfCallsInHalfOpenState(2)
                                .recordException(HotelCalls::transientFailure)
                                .build());
        breaker.getEventPublisher()
                .onStateTransition(
                        event -> log.info("Circuit {} {}", name, event.getStateTransition()));
    }

    <T> T call(Supplier<T> request) {
        try {
            // One logical call counts once even when it takes several HTTP attempts.
            return breaker.executeSupplier(() -> retry.executeSupplier(request));
        } catch (RestClientException | IllegalStateException | CallNotPermittedException ex) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Hotel service unavailable", ex);
        }
    }

    static boolean permanentRejection(Throwable error) {
        return error instanceof HttpClientErrorException && !transientFailure(error);
    }

    private static boolean transientFailure(Throwable error) {
        return error instanceof ResourceAccessException
                || error instanceof HttpServerErrorException
                || (error instanceof HttpClientErrorException ex
                        && (ex.getStatusCode().value() == 429 || ex.getStatusCode().value() == 408))
                || (error instanceof IllegalStateException
                        && error.getMessage() != null
                        && error.getMessage().startsWith("No instances available"));
    }
}
