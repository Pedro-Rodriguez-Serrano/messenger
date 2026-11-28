package dev.pedro.messenger.conversations.internal;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByDirectKey(String directKey);

    /** Carga la conversación y bloquea su fila hasta el fin de la transacción. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Conversation c where c.id = :id")
    Optional<Conversation> findByIdForUpdate(@Param("id") UUID id);

    /** Crea un chat directo si no existe. Devuelve 1 si lo creó, 0 si ya existía. */
    @Modifying
    @Query(value = "INSERT INTO conversations (id, type, direct_key) VALUES (:id, 'direct', :key) "
            + "ON CONFLICT (direct_key) WHERE direct_key IS NOT NULL DO NOTHING",
            nativeQuery = true)
    int insertDirectIfAbsent(@Param("id") UUID id, @Param("key") String key);
}