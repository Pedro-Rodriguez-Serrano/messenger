package dev.pedro.messenger.identity.internal;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final RegistrationService registration;
    private final LoginService login;
    private final TokenService tokens;
    private final RefreshTokenService refreshTokens;
    private final ProfileService profiles;
    private final AuthRateLimits limits;

    public AuthController(RegistrationService registration, LoginService login, TokenService tokens,
                          RefreshTokenService refreshTokens, ProfileService profiles, AuthRateLimits limits) {
        this.registration = registration;
        this.login = login;
        this.tokens = tokens;
        this.refreshTokens = refreshTokens;
        this.profiles = profiles;
        this.limits = limits;
    }

    /** POST /api/v1/auth/register. 201, 400 (validación), 409 (ya existe) o 429. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        limits.checkRegister(http.getRemoteAddr());
        User user = registration.register(
                request.username(), request.email(), request.password(), request.displayName());
        return newSession(user);
    }

    /** POST /api/v1/auth/login. 200, 400, 401 (credenciales incorrectas) o 429. */
    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        limits.checkLogin(http.getRemoteAddr(), request.identifier());
        User user = login.login(request.identifier(), request.password());
        return newSession(user);
    }

    /** POST /api/v1/auth/refresh. 200 con un par de tokens nuevo, 400, 401 o 429. */
    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request, HttpServletRequest http) {
        limits.checkRefresh(http.getRemoteAddr());
        RefreshTokenService.Rotated rotated = refreshTokens.rotate(request.refreshToken());
        User user = profiles.getById(rotated.userId()); // si la cuenta ya no existe, 401
        return AuthResponse.of(tokens.issue(user), rotated.newToken(), user);
    }

    /** POST /api/v1/auth/logout. 204 siempre: es idempotente. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@Valid @RequestBody RefreshRequest request) {
        refreshTokens.revoke(request.refreshToken());
    }

    private AuthResponse newSession(User user) {
        return AuthResponse.of(tokens.issue(user), refreshTokens.issueNewFamily(user.getId()), user);
    }
}