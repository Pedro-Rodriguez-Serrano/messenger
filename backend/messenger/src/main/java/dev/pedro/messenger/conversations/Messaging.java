package dev.pedro.messenger.conversations;

import java.util.List;
import java.util.UUID;

/** API pública de mensajería para otros módulos (por ejemplo, el gateway de tiempo real). */
public interface Messaging {

    /**
     * Guarda un mensaje. Idempotente por clientId: un reintento devuelve el original.
     * @throws MessagingException FORBIDDEN si no participas, NOT_FOUND, CONFLICT si el clientId
     *         ya se usó en otra conversación
     */
    SendResult send(UUID userId, UUID conversationId, UUID clientId, String content);

    /**
     * Devuelve los mensajes que faltan por conversación (hasta 100 cada una).
     * Las conversaciones donde el usuario no participa se omiten sin error.
     */
    List<ConversationSync> sync(UUID userId, List<SyncCursor> cursors);

    /**
     * Marca la conversación como leída hasta upToSeq. El puntero nunca retrocede.
     * @throws MessagingException FORBIDDEN si no participas, NOT_FOUND, INVALID si upToSeq
     *         es menor que 1 o mayor que el último mensaje
     */
    ReadResult markRead(UUID userId, UUID conversationId, long upToSeq);

    /**
     * Ids de los participantes de una conversación.
     * @throws MessagingException FORBIDDEN si no participas, NOT_FOUND si no existe
     */
    List<UUID> participants(UUID userId, UUID conversationId);
}