package ru.mephi.bookeyman.booking.user;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.mephi.bookeyman.booking.user.UserDtos.CreateUser;
import ru.mephi.bookeyman.booking.user.UserDtos.UpdateUser;
import ru.mephi.bookeyman.booking.user.UserDtos.UserResponse;

@Tag(name = "Пользователи (ADMIN)")
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/user")
@PreAuthorize("hasRole('ADMIN')")
public class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @Operation(summary = "Создать пользователя")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUser request) {
        return UserResponse.from(
                users.create(request.username(), request.password(), request.role()));
    }

    @Operation(summary = "Получить список пользователей")
    @GetMapping
    public List<UserResponse> list() {
        return users.list().stream().map(UserResponse::from).toList();
    }

    @Operation(summary = "Найти пользователя")
    @GetMapping("/{id}")
    public UserResponse get(@PathVariable UUID id) {
        return UserResponse.from(users.get(id));
    }

    @Operation(summary = "Изменить пользователя")
    @PatchMapping
    public UserResponse update(@RequestParam UUID id, @Valid @RequestBody UpdateUser request) {
        return UserResponse.from(users.update(id, request));
    }

    @Operation(summary = "Удалить пользователя")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestParam UUID id) {
        users.delete(id);
    }
}
