package dev.pedro.messenger.identity.internal;

/** Datos de edición de perfil inválidos. Se traduce a HTTP 400. */
public class ProfileUpdateException extends RuntimeException {
    public ProfileUpdateException(String message) {
        super(message);
    }
}