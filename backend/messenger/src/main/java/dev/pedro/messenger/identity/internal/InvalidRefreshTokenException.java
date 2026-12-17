package dev.pedro.messenger.identity.internal;

/** Token de refresco inválido, caducado o ya usado. Se traduce a HTTP 401. */
public class InvalidRefreshTokenException extends RuntimeException {
    public InvalidRefreshTokenException() {
        super("Sesión caducada o inválida");
    }
}