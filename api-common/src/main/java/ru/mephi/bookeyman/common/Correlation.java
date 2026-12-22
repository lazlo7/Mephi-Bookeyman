package ru.mephi.bookeyman.common;

import java.util.UUID;
import java.util.regex.Pattern;

public record Correlation(String requestId, String traceId) {
    public static final String REQUEST_HEADER = "X-Request-Id";
    public static final String TRACE_HEADER = "X-Trace-Id";
    public static final String BOOKING_HEADER = "X-Booking-Id";
    private static final Pattern ID = Pattern.compile("[a-zA-Z0-9._-]{1,64}");

    public static Correlation from(String requestId, String traceId) {
        return new Correlation(
                requestId == null ? UUID.randomUUID().toString() : requestId,
                valid(traceId) ? traceId : UUID.randomUUID().toString());
    }

    public static boolean valid(String value) {
        return value != null && ID.matcher(value).matches();
    }
}
