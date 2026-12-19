package ru.mephi.bookeyman.hotel.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public final class CatalogDtos {
    private CatalogDtos() {}

    public record CreateHotel(
            @NotBlank @Size(max = 120) String name, @NotBlank @Size(max = 255) String address) {}

    public record UpdateHotel(@Size(max = 120) String name, @Size(max = 255) String address) {}

    public record HotelResponse(long id, String name, String address) {
        static HotelResponse from(Hotel hotel) {
            return new HotelResponse(hotel.getId(), hotel.getName(), hotel.getAddress());
        }
    }

    public record CreateRoom(
            @NotNull @Positive Long hotelId,
            @NotBlank @Size(max = 20) String number,
            Boolean available) {}

    public record UpdateRoom(@Size(max = 20) String number, Boolean available) {}

    public record RoomResponse(
            long id, long hotelId, String number, boolean available, long timesBooked) {
        static RoomResponse from(Room room) {
            return new RoomResponse(
                    room.getId(),
                    room.getHotel().getId(),
                    room.getNumber(),
                    room.isAvailable(),
                    room.getTimesBooked());
        }
    }
}
