package ru.mephi.bookeyman.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class ServletTraceFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(ServletTraceFilter.class);
    private final ObjectMapper json;

    public ServletTraceFilter(ObjectMapper json) {
        this.json = json;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var ids =
                Correlation.from(
                        request.getHeader(Correlation.REQUEST_HEADER),
                        request.getHeader(Correlation.TRACE_HEADER));
        response.setHeader(Correlation.TRACE_HEADER, ids.traceId());
        if (!Correlation.valid(ids.requestId())) {
            response.setStatus(400);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            json.writeValue(response.getOutputStream(), ApiError.of(HttpStatus.BAD_REQUEST));
            return;
        }
        request.setAttribute("correlation", ids);
        response.setHeader(Correlation.REQUEST_HEADER, ids.requestId());
        try (var trace = MDC.putCloseable("traceId", ids.traceId());
                var id = MDC.putCloseable("requestId", ids.requestId())) {
            String booking = request.getHeader(Correlation.BOOKING_HEADER);
            if (Correlation.valid(booking)) MDC.put("bookingId", booking);
            try {
                chain.doFilter(request, response);
            } finally {
                log.atInfo()
                        .addKeyValue("method", request.getMethod())
                        .addKeyValue("path", request.getRequestURI())
                        .addKeyValue("status", response.getStatus())
                        .log("HTTP request");
                MDC.remove("bookingId");
            }
        }
    }
}
