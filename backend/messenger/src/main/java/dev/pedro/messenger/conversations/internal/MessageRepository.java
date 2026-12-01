package dev.pedro.messenger.conversations.internal;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    Optional<Message> findBySenderIdAndClientId(UUID senderId, UUID clientId);

    Optional<Message> findByConversationIdAndSeq(UUID conversationId, long seq);

    List<Message> findByConversationIdOrderBySeqDesc(UUID conversationId, Pageable pageable);

    List<Message> findByConversationIdAndSeqLessThanOrderBySeqDesc(
            UUID conversationId, long seq, Pageable pageable);

    List<Message> findByConversationIdAndSeqGreaterThanOrderBySeqAsc(
            UUID conversationId, long seq, Pageable pageable);

    /** Mensajes de otros (o de sistema) posteriores a un seq: los "no leídos". */
    @Query("select count(m) from Message m where m.conversationId = :cid and m.seq > :seq "
            + "and (m.senderId is null or m.senderId <> :me)")
    long countUnread(@Param("cid") UUID conversationId, @Param("seq") long seq, @Param("me") UUID me);
}