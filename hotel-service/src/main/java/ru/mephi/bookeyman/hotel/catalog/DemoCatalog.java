package ru.mephi.bookeyman.hotel.catalog;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("demo")
public class DemoCatalog implements CommandLineRunner {
    private final HotelRepository hotels;
    private final RoomRepository rooms;

    public DemoCatalog(HotelRepository hotels, RoomRepository rooms) {
        this.hotels = hotels;
        this.rooms = rooms;
    }

    @Override
    @Transactional
    public void run(String... args) {
        Hotel north = hotels.save(new Hotel("Север", "Москва, ул. Лесная, 12"));
        Hotel river = hotels.save(new Hotel("У реки", "Казань, ул. Речная, 7"));
        rooms.save(new Room(north, "101", true));
        rooms.save(new Room(north, "102", true));
        rooms.save(new Room(north, "201", false));
        rooms.save(new Room(river, "101", true));
        rooms.save(new Room(river, "202A", true));
    }
}
