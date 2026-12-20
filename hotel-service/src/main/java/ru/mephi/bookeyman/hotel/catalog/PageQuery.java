package ru.mephi.bookeyman.hotel.catalog;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record PageQuery(Integer page, Integer size, String sort) {
    PageRequest toPageRequest(Sort order) {
        int index = page == null ? 0 : page;
        int limit = size == null ? 20 : size;
        if (index < 0 || limit < 1 || limit > 100 || (long) index * limit > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid page or size");
        }

        return PageRequest.of(index, limit, order);
    }

    PageRequest toPageRequest(Set<String> allowedFields) {
        String[] parts = sort == null ? new String[] {"id"} : sort.split(",", -1);
        if (parts.length > 2 || !allowedFields.contains(parts[0])) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid sort field");
        }
        var direction =
                parts.length == 1
                        ? Sort.Direction.ASC
                        : Sort.Direction.fromOptionalString(parts[1])
                                .orElseThrow(
                                        () ->
                                                new ResponseStatusException(
                                                        HttpStatus.BAD_REQUEST,
                                                        "Invalid sort direction"));
        Sort order = Sort.by(direction, parts[0]);
        if (!parts[0].equals("id")) order = order.and(Sort.by("id"));
        return toPageRequest(order);
    }
}
