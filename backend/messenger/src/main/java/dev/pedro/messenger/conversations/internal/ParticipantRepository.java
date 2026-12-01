package dev.pedro.messenger.conversations.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ParticipantRepository extends JpaRepository<ConversationParticipant, ParticipantId> {

    @Query("select p.id.conversationId from ConversationParticipant p where p.id.userId = :userId")
    List<UUID> findConversationIdsByUser(@Param("userId") UUID userId);

    @Query("select p from ConversationParticipant p where p.id.conversationId in :ids")
    List<ConversationParticipant> findByConversationIds(@Param("ids") Collection<UUID> ids);

    @Query("select p.id.userId from ConversationParticipant p where p.id.conversationId = :cid")
    List<UUID> findUserIdsByConversation(@Param("cid") UUID conversationId);

    /**
     * Avanza el puntero de lectura solo si el nuevo valor es mayor. Es atómico:
     * dos peticiones simultáneas no pueden hacerlo retroceder. Devuelve 1 si avanzó, 0 si no.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "UPDATE conversation_participants SET last_read_seq = :seq "
            + "WHERE conversation_id = :cid AND user_id = :uid AND last_read_seq < :seq",
            nativeQuery = true)
    int advanceLastRead(@Param("cid") UUID conversationId, @Param("uid") UUID userId,
                        @Param("seq") long seq);
}