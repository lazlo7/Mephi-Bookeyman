package ru.mephi.bookeyman.booking.user;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.mephi.bookeyman.booking.user.UserDtos.Credentials;
import ru.mephi.bookeyman.booking.user.UserDtos.TokenResponse;

@RestController
@RequestMapping("/user")
public class AuthController {
    private final UserService users;
    private final TokenService tokens;

    public AuthController(UserService users, TokenService tokens) {
        this.users = users;
        this.tokens = tokens;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public TokenResponse register(@Valid @RequestBody Credentials credentials) {
        return tokens.issue(
                users.create(credentials.username(), credentials.password(), Role.USER));
    }

    @PostMapping("/auth")
    public TokenResponse login(@Valid @RequestBody Credentials credentials) {
        return tokens.issue(users.authenticate(credentials));
    }
}
