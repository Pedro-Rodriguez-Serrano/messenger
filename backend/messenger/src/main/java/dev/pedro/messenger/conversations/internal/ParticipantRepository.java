package dev.pedro.messenger.conversations.internal;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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
}