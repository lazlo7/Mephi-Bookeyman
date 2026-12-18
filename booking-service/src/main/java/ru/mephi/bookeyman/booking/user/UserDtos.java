package ru.mephi.bookeyman.booking.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class UserDtos {
    private static final String USERNAME = "[\\p{L}\\p{N}_.-]{3,64}";

    private UserDtos() {}

    public record Credentials(
            @NotNull @Pattern(regexp = USERNAME) String username,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    public record CreateUser(
            @NotNull @Pattern(regexp = USERNAME) String username,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotNull Role role) {}

    public record UpdateUser(
            @Pattern(regexp = USERNAME) String username,
            @Size(min = 8, max = 72) String password,
            Role role) {}

    public record UserResponse(UUID id, String username, Role role) {
        static UserResponse from(User user) {
            return new UserResponse(user.getId(), user.getUsername(), user.getRole());
        }
    }

    public record TokenResponse(String token) {}
}
