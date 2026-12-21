package ru.mephi.bookeyman.booking.user;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import ru.mephi.bookeyman.booking.user.UserDtos.Credentials;
import ru.mephi.bookeyman.booking.user.UserDtos.UpdateUser;

@Service
@Transactional(readOnly = true)
public class UserService {
    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final String dummyHash;

    public UserService(UserRepository users, PasswordEncoder passwords) {
        this.users = users;
        this.passwords = passwords;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public User create(String username, String password, Role role) {
        validatePassword(password);
        return save(new User(username, passwords.encode(password), role));
    }

    public User authenticate(Credentials credentials) {
        validatePassword(credentials.password());
        var user = users.findByUsername(credentials.username());
        // Always run BCrypt, even for an unknown username.
        boolean matches =
                passwords.matches(
                        credentials.password(), user.map(User::getPassword).orElse(dummyHash));
        if (!matches || user.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Invalid username or password");
        }
        return user.get();
    }

    public List<User> list() {
        return users.findAll(Sort.by("username"));
    }

    public User get(UUID id) {
        return users.findById(id)
                .orElseThrow(
                        () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @Transactional
    public User update(UUID id, UpdateUser changes) {
        if (changes.username() == null && changes.password() == null && changes.role() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No changes supplied");
        }
        User user = get(id);
        String password = null;
        if (changes.password() != null) {
            validatePassword(changes.password());
            password = passwords.encode(changes.password());
        }
        user.update(changes.username(), password, changes.role());
        return save(user);
    }

    @Transactional
    public void delete(UUID id) {
        users.delete(get(id));
        try {
            users.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User has booking history", ex);
        }
    }

    private User save(User user) {
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username already taken", ex);
        } catch (OptimisticLockingFailureException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User has changed", ex);
        }
    }

    private void validatePassword(String password) {
        if (password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid password");
        }
    }
}
