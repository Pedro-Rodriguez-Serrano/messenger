package dev.pedro.messenger.conversations;

/** Error de negocio visible para otros módulos. Los nombres de Reason coinciden con los códigos del WebSocket. */
public class MessagingException extends RuntimeException {

    public enum Reason { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }

    private final Reason reason;

    public MessagingException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}