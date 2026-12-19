package ru.mephi.bookeyman.hotel.catalog;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.CreateHotel;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.HotelResponse;
import ru.mephi.bookeyman.hotel.catalog.CatalogDtos.UpdateHotel;

@Service
@Transactional(readOnly = true)
public class HotelService {
    private final HotelRepository hotels;

    public HotelService(HotelRepository hotels) {
        this.hotels = hotels;
    }

    public Page<HotelResponse> list(String name, String address, Pageable page) {
        return hotels.findByNameContainingIgnoreCaseAndAddressContainingIgnoreCase(
                        name.strip(), address.strip(), page)
                .map(HotelResponse::from);
    }

    public Hotel get(long id) {
        return hotels.findById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Hotel not found"));
    }

    @Transactional
    public HotelResponse create(CreateHotel request) {
        return HotelResponse.from(hotels.save(new Hotel(request.name(), request.address())));
    }

    @Transactional
    public HotelResponse update(long id, UpdateHotel changes) {
        if ((changes.name() == null && changes.address() == null)
                || (changes.name() != null && changes.name().isBlank())
                || (changes.address() != null && changes.address().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid hotel changes");
        }
        Hotel hotel = get(id);
        hotel.update(changes.name(), changes.address());
        return HotelResponse.from(hotel);
    }

    @Transactional
    public void delete(long id) {
        hotels.delete(get(id));
    }
}
