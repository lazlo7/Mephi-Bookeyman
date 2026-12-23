package ru.mephi.bookeyman.hotel.catalog;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Set;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PostAuthorize;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateRoom;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.RoomResponse;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.UpdateRoom;

@Tag(name = "Номера")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/rooms")
@PreAuthorize("hasRole('ADMIN')")
public class RoomController {
    private static final Set<String> SORT_FIELDS = Set.of("id", "number", "timesBooked");
    private final RoomService rooms;

    public RoomController(RoomService rooms) {
        this.rooms = rooms;
    }

    @Operation(summary = "Найти номера по датам и гостинице")
    @GetMapping
    @PreAuthorize("hasRole('ADMIN') or (hasRole('USER') and #available)")
    public PagedModel<RoomResponse> list(
            @RequestParam(required = false) Long hotelId,
            @RequestParam(defaultValue = "true") boolean available,
            @ParameterObject @ModelAttribute StayDates dates,
            @ParameterObject @ModelAttribute PageQuery page) {
        return new PagedModel<>(
                rooms.list(hotelId, available, dates, page.toPageRequest(SORT_FIELDS)));
    }

    @Operation(summary = "Подобрать свободные номера по загрузке")
    @GetMapping("/recommend")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public PagedModel<RoomResponse> recommend(
            @RequestParam(required = false) Long hotelId,
            @ParameterObject @ModelAttribute StayDates dates,
            @ParameterObject @ModelAttribute PageQuery page) {
        return new PagedModel<>(
                rooms.list(hotelId, true, dates, page.toPageRequest(Sort.by("timesBooked", "id"))));
    }

    @Operation(summary = "Получить загрузку за период (ADMIN)")
    @GetMapping("/statistics")
    public PagedModel<RoomStatistics> statistics(
            @RequestParam(required = false) Long hotelId,
            @ParameterObject @ModelAttribute StayDates dates,
            @ParameterObject @ModelAttribute PageQuery page) {
        return new PagedModel<>(rooms.statistics(hotelId, dates, page.toPageRequest(SORT_FIELDS)));
    }

    @Operation(summary = "Получить номер")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    @PostAuthorize("returnObject.available() or hasRole('ADMIN')")
    public RoomResponse get(@PathVariable long id) {
        return rooms.get(id);
    }

    @Operation(summary = "Создать номер (ADMIN)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(@Valid @RequestBody CreateRoom request) {
        return rooms.create(request);
    }

    @Operation(summary = "Изменить номер (ADMIN)")
    @PatchMapping("/{id}")
    public RoomResponse update(@PathVariable long id, @Valid @RequestBody UpdateRoom request) {
        return rooms.update(id, request);
    }

    @Operation(summary = "Удалить номер (ADMIN)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        rooms.delete(id);
    }
}
