package dev.pedro.messenger.identity.internal;

/** Respuesta de register, login y refresh, según el contrato. */
public record AuthResponse(String accessToken, String refreshToken, String tokenType,
                           long expiresIn, UserResponse user) {

    static AuthResponse of(TokenService.IssuedToken token, String refreshToken, User user) {
        return new AuthResponse(token.value(), refreshToken, "Bearer", token.expiresInSeconds(),
                UserResponse.from(user));
    }
}