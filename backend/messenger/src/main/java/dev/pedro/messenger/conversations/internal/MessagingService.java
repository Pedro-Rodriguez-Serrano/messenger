package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.conversations.ConversationSync;
import dev.pedro.messenger.conversations.Messaging;
import dev.pedro.messenger.conversations.MessagingException;
import dev.pedro.messenger.conversations.SendResult;
import dev.pedro.messenger.conversations.SyncCursor;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import dev.pedro.messenger.conversations.ReadResult;

/** Fachada pública: traduce entre la API del módulo y su servicio interno. */
@Service
public class MessagingService implements Messaging {

    private final ConversationService service;

    public MessagingService(ConversationService service) {
        this.service = service;
    }

    @Override
    public SendResult send(UUID userId, UUID conversationId, UUID clientId, String content) {
        try {
            var result = service.send(userId, conversationId, clientId, content);
            return new SendResult(result.value().toView(), !result.created());
        } catch (ConversationException e) {
            throw translate(e);
        }
    }

    @Override
    public List<ConversationSync> sync(UUID userId, List<SyncCursor> cursors) {
        try {
            List<ConversationSync> out = new ArrayList<>();
            for (SyncCursor cursor : cursors) {
                service.syncAfter(userId, cursor.conversationId(), cursor.afterSeq()).ifPresent(slice ->
                        out.add(new ConversationSync(cursor.conversationId(),
                                slice.messages().stream().map(MessageResponse::toView).toList(),
                                slice.hasMore())));
            }
            return out;
        } catch (ConversationException e) {
            throw translate(e);
        }
    }

    private static MessagingException translate(ConversationException e) {
        return new MessagingException(MessagingException.Reason.valueOf(e.reason().name()), e.getMessage());
    }

    @Override
    public ReadResult markRead(UUID userId, UUID conversationId, long upToSeq) {
        try {
            return service.markRead(userId, conversationId, upToSeq);
        } catch (ConversationException e) {
            throw translate(e);
        }
    }

    @Override
    public List<UUID> participants(UUID userId, UUID conversationId) {
        try {
            return service.participantIds(userId, conversationId);
        } catch (ConversationException e) {
            throw translate(e);
        }
    }
}