package dev.pedro.messenger.identity.internal;

import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UsersController {

    private final ProfileService profiles;

    public UsersController(ProfileService profiles) {
        this.profiles = profiles;
    }

    /** GET /api/v1/users/me. Requiere token. */
    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        return UserResponse.from(profiles.getById(UUID.fromString(jwt.getSubject())));
    }

    /** PATCH /api/v1/users/me: edita nombre visible y mensaje personal. 200, 400 o 401. */
    @PatchMapping("/me")
    public UserResponse updateMe(@AuthenticationPrincipal Jwt jwt,
                                 @Valid @RequestBody UpdateProfileRequest body) {
        return UserResponse.from(profiles.update(
                UUID.fromString(jwt.getSubject()), body.displayName(), body.personalMessage()));
    }
}