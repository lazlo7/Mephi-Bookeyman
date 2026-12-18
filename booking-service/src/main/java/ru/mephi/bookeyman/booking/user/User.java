package ru.mephi.bookeyman.booking.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {
    @Id @GeneratedValue private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String username;

    @Column(nullable = false, length = 60)
    private String password;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Version private long version;

    protected User() {}

    User(String username, String password, Role role) {
        this.username = username;
        this.password = password;
        this.role = role;
    }

    void update(String username, String password, Role role) {
        if (username != null) this.username = username;
        if (password != null) this.password = password;
        if (role != null) this.role = role;
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    String getPassword() {
        return password;
    }

    public Role getRole() {
        return role;
    }

    long getVersion() {
        return version;
    }
}
