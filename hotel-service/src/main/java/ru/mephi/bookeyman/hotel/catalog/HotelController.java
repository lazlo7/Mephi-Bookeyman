package ru.mephi.bookeyman.hotel.catalog;

import jakarta.validation.Valid;
import java.util.Set;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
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
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateHotel;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.HotelResponse;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.UpdateHotel;

@RestController
@RequestMapping("/api/hotels")
@PreAuthorize("hasRole('ADMIN')")
public class HotelController {
    private static final Set<String> SORT_FIELDS = Set.of("id", "name", "address");
    private final HotelService hotels;

    public HotelController(HotelService hotels) {
        this.hotels = hotels;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public PagedModel<HotelResponse> list(
            @RequestParam(defaultValue = "") String name,
            @RequestParam(defaultValue = "") String address,
            @ModelAttribute PageQuery page) {
        return new PagedModel<>(hotels.list(name, address, page.toPageRequest(SORT_FIELDS)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public HotelResponse get(@PathVariable long id) {
        return HotelResponse.from(hotels.get(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HotelResponse create(@Valid @RequestBody CreateHotel request) {
        return hotels.create(request);
    }

    @PatchMapping("/{id}")
    public HotelResponse update(@PathVariable long id, @Valid @RequestBody UpdateHotel request) {
        return hotels.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) {
        hotels.delete(id);
    }
}
