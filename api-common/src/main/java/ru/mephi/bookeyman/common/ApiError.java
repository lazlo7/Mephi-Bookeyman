package ru.mephi.bookeyman.common;

import org.springframework.http.HttpStatus;

public record ApiError(int status, String message) {
    public static ApiError of(HttpStatus status) {
        return new ApiError(status.value(), status.getReasonPhrase());
    }
}
