package ru.mephi.bookeyman.booking.user;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("demo")
public class DemoUsers implements CommandLineRunner {
    private final UserService users;

    public DemoUsers(UserService users) {
        this.users = users;
    }

    @Override
    public void run(String... args) {
        users.create("admin", "demo-admin", Role.ADMIN);
        users.create("user", "demo-user", Role.USER);
    }
}
