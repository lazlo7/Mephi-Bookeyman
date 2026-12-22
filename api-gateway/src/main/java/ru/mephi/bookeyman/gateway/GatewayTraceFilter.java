package ru.mephi.bookeyman.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import ru.mephi.bookeyman.common.ApiError;
import ru.mephi.bookeyman.common.Correlation;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayTraceFilter implements WebFilter {
    private static final Logger log = LoggerFactory.getLogger(GatewayTraceFilter.class);
    private final byte[] invalid;

    public GatewayTraceFilter(ObjectMapper json) throws IOException {
        invalid = json.writeValueAsBytes(ApiError.of(HttpStatus.BAD_REQUEST));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        var request = exchange.getRequest();
        var response = exchange.getResponse();
        var headers = request.getHeaders();
        var ids =
                Correlation.from(
                        headers.getFirst(Correlation.REQUEST_HEADER),
                        headers.getFirst(Correlation.TRACE_HEADER));
        if (!Correlation.valid(ids.requestId())) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            response.getHeaders().set(Correlation.TRACE_HEADER, ids.traceId());
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response.writeWith(Mono.just(response.bufferFactory().wrap(invalid)));
        }
        var forwarded =
                request.mutate()
                        .headers(
                                h -> {
                                    h.set(Correlation.REQUEST_HEADER, ids.requestId());
                                    h.set(Correlation.TRACE_HEADER, ids.traceId());
                                    h.remove(Correlation.BOOKING_HEADER);
                                })
                        .build();
        response.beforeCommit(
                () -> {
                    response.getHeaders().set(Correlation.REQUEST_HEADER, ids.requestId());
                    response.getHeaders().set(Correlation.TRACE_HEADER, ids.traceId());
                    log.atInfo()
                            .addKeyValue("traceId", ids.traceId())
                            .addKeyValue("requestId", ids.requestId())
                            .addKeyValue("method", request.getMethod())
                            .addKeyValue("path", request.getPath().value())
                            .addKeyValue(
                                    "status",
                                    response.getStatusCode() == null
                                            ? 200
                                            : response.getStatusCode().value())
                            .log("Gateway request");
                    return Mono.empty();
                });
        return chain.filter(exchange.mutate().request(forwarded).build());
    }
}
