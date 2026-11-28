package dev.pedro.messenger.conversations.internal;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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
}