package dev.pedro.messenger.identity.internal;

/** Demasiados intentos. Se traduce a HTTP 429 con la cabecera Retry-After. */
public class TooManyRequestsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(long retryAfterSeconds) {
        super("Demasiados intentos; espera " + retryAfterSeconds + " segundos");
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long retryAfterSeconds() { return retryAfterSeconds; }
}