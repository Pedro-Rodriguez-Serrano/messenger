package dev.pedro.messenger.conversations.internal;

/** Error de negocio de conversaciones. El Reason decide el código HTTP. */
public class ConversationException extends RuntimeException {

    public enum Reason { INVALID, FORBIDDEN, NOT_FOUND, CONFLICT }

    private final Reason reason;

    public ConversationException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason reason() { return reason; }
}