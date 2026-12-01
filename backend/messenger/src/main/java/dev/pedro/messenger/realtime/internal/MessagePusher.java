package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.conversations.MessageSaved;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import dev.pedro.messenger.conversations.ConversationCreated;
import dev.pedro.messenger.conversations.ConversationRead;
import java.util.Map;
import java.util.UUID;

/** Empuja message.new a los participantes conectados, solo cuando el mensaje ya está confirmado en la BDD. */
@Component
class MessagePusher {

    private final ConnectionRegistry registry;
    private final EventSender sender;
    private final OriginTracker origin;

    MessagePusher(ConnectionRegistry registry, EventSender sender, OriginTracker origin) {
        this.registry = registry;
        this.sender = sender;
        this.origin = origin;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onMessageSaved(MessageSaved event) {
        String skip = origin.get(); // la conexión emisora recibe message.ack, no message.new
        for (UUID userId : event.participantIds()) {
            for (Connection connection : registry.of(userId)) {
                if (!connection.id().equals(skip)) {
                    sender.send(connection, "message.new", null, Map.of("message", event.message()));
                }
            }
        }
    }

    /** Avisa a todas las conexiones de los dos participantes de que hay un chat nuevo. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onConversationCreated(ConversationCreated event) {
        for (UUID userId : event.participantIds()) {
            for (Connection connection : registry.of(userId)) {
                sender.send(connection, "conversation.new", null,
                        Map.of("conversation", event.conversation()));
            }
        }
    }

    /** Avisa de que alguien ha leído, a todos los participantes salvo la conexión que lo envió. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onConversationRead(ConversationRead event) {
        String skip = origin.get();
        for (UUID userId : event.participantIds()) {
            for (Connection connection : registry.of(userId)) {
                if (!connection.id().equals(skip)) {
                    sender.send(connection, "read", null, Map.of(
                            "conversationId", event.conversationId(),
                            "userId", event.userId(),
                            "upToSeq", event.upToSeq()));
                }
            }
        }
    }
}