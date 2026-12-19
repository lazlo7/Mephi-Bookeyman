package ru.mephi.bookeyman.hotel.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "hotels")
public class Hotel {
    @Id @GeneratedValue private Long id;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false)
    private String address;

    @Version private long version;

    protected Hotel() {}

    Hotel(String name, String address) {
        this.name = name.strip();
        this.address = address.strip();
    }

    void update(String name, String address) {
        if (name != null) this.name = name.strip();
        if (address != null) this.address = address.strip();
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }
}
