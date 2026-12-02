package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import dev.pedro.messenger.conversations.ConversationCreated;
import dev.pedro.messenger.conversations.internal.ConversationException.Reason;
import dev.pedro.messenger.identity.UserDirectory;
import dev.pedro.messenger.identity.UserSummary;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import dev.pedro.messenger.conversations.MessageSaved;
import org.springframework.context.ApplicationEventPublisher;
import dev.pedro.messenger.conversations.ConversationRead;
import dev.pedro.messenger.conversations.ReadReceipt;
import dev.pedro.messenger.conversations.ReadResult;

@Service
public class ConversationService {

    private static final int MAX_LIMIT = 100;

    /** Resultado de una operación que puede crear algo nuevo (201) o devolver lo existente (200). */
    public record Created<T>(T value, boolean created) {}

    private final ConversationRepository conversations;
    private final ParticipantRepository participants;
    private final MessageRepository messages;
    private final UserDirectory users;
    private final ContactDirectory contacts;
    private final ApplicationEventPublisher events;

    public ConversationService(ConversationRepository conversations, ParticipantRepository participants,
                               MessageRepository messages, UserDirectory users, ContactDirectory contacts,
                               ApplicationEventPublisher events) {
        this.conversations = conversations;
        this.participants = participants;
        this.messages = messages;
        this.users = users;
        this.contacts = contacts;
        this.events = events;
    }

    /** Mis conversaciones, la de actividad más reciente primero. */
    @Transactional(readOnly = true)
    public List<ConversationResponse> listMine(UUID me) {
        List<UUID> ids = participants.findConversationIdsByUser(me);
        if (ids.isEmpty()) return List.of();
        List<Conversation> sorted = conversations.findAllById(ids).stream()
                .sorted(Comparator.comparing(Conversation::lastActivity, Comparator.reverseOrder()))
                .toList();
        return toResponses(sorted, me);
    }

    /**
     * Abre (o recupera) la conversación directa con un amigo. Es idempotente.
     * @throws ConversationException INVALID si eres tú, NOT_FOUND si no existe el usuario,
     *         FORBIDDEN si no sois amigos
     */
    @Transactional
    public Created<ConversationResponse> openDirect(UUID me, UUID otherId) {
        if (me.equals(otherId)) {
            throw new ConversationException(Reason.INVALID, "No puedes abrir una conversación contigo mismo");
        }
        if (users.findAllByIds(List.of(otherId)).isEmpty()) {
            throw new ConversationException(Reason.NOT_FOUND, "No existe ese usuario");
        }
        if (!contacts.areFriends(me, otherId)) {
            throw new ConversationException(Reason.FORBIDDEN, "Solo puedes chatear con tus amigos");
        }

        String key = directKey(me, otherId);
        UUID newId = UUID.randomUUID();
        boolean created = conversations.insertDirectIfAbsent(newId, key) == 1;
        if (created) {
            participants.save(new ConversationParticipant(newId, me));
            participants.save(new ConversationParticipant(newId, otherId));
        }
        Conversation conversation = conversations.findByDirectKey(key).orElseThrow();
        ConversationResponse response = toResponses(List.of(conversation), me).get(0);
        if (created) {
            // Dentro de la transacción: los oyentes AFTER_COMMIT solo lo reciben si se confirma
            events.publishEvent(new ConversationCreated(response.toView(), List.of(me, otherId)));
        }
        return new Created<>(response, created);
    }

    /**
     * Guarda un mensaje. Idempotente por clientId: un reintento devuelve el original sin duplicar.
     * @throws ConversationException NOT_FOUND, FORBIDDEN si no participas, CONFLICT si el clientId
     *         ya se usó en otra conversación
     */
    @Transactional
    public Created<MessageResponse> send(UUID me, UUID conversationId, UUID clientId, String content) {
        requireParticipant(me, conversationId);
        // Bloquea la fila: dos envíos simultáneos no pueden recibir el mismo seq
        Conversation conversation = conversations.findByIdForUpdate(conversationId)
                .orElseThrow(() -> new ConversationException(Reason.NOT_FOUND, "La conversación no existe"));

        Optional<Message> existing = messages.findBySenderIdAndClientId(me, clientId);
        if (existing.isPresent()) {
            if (!existing.get().getConversationId().equals(conversationId)) {
                throw new ConversationException(Reason.CONFLICT,
                        "Ese clientId ya se usó en otra conversación");
            }
            return new Created<>(MessageResponse.from(existing.get()), false);
        }

        Message saved = messages.saveAndFlush(
                new Message(conversationId, conversation.nextSeq(), me, content, clientId));
        MessageResponse response = MessageResponse.from(saved);
        // Se publica dentro de la transacción: los oyentes AFTER_COMMIT solo lo reciben si se confirma
        events.publishEvent(new MessageSaved(response.toView(),
                participants.findUserIdsByConversation(conversationId)));
        return new Created<>(response, true);}

    /**
     * Historial paginado por cursor, del más reciente al más antiguo.
     * @param before si no es null, solo mensajes con seq menor
     * @throws ConversationException INVALID si limit o before no son válidos
     */
    @Transactional(readOnly = true)
    public MessagePageResponse listMessages(UUID me, UUID conversationId, Long before, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ConversationException(Reason.INVALID, "limit debe estar entre 1 y " + MAX_LIMIT);
        }
        if (before != null && before < 1) {
            throw new ConversationException(Reason.INVALID, "before debe ser mayor que 0");
        }
        requireParticipant(me, conversationId);

        Pageable page = PageRequest.of(0, limit + 1); // uno de más para saber si hay otra página
        List<Message> rows = before == null
                ? messages.findByConversationIdOrderBySeqDesc(conversationId, page)
                : messages.findByConversationIdAndSeqLessThanOrderBySeqDesc(conversationId, before, page);

        boolean hasMore = rows.size() > limit;
        List<Message> pageRows = hasMore ? rows.subList(0, limit) : rows;
        Long nextCursor = hasMore ? pageRows.get(pageRows.size() - 1).getSeq() : null;
        return new MessagePageResponse(pageRows.stream().map(MessageResponse::from).toList(), nextCursor);
    }

    private void requireParticipant(UUID me, UUID conversationId) {
        if (!conversations.existsById(conversationId)) {
            throw new ConversationException(Reason.NOT_FOUND, "La conversación no existe");
        }
        if (!participants.existsById(new ParticipantId(conversationId, me))) {
            throw new ConversationException(Reason.FORBIDDEN, "No eres participante de esta conversación");
        }
    }

    /** "idMenor:idMayor": A-B y B-A producen la misma clave. */
    static String directKey(UUID a, UUID b) {
        String x = a.toString();
        String y = b.toString();
        return x.compareTo(y) < 0 ? x + ":" + y : y + ":" + x;
    }

    private List<ConversationResponse> toResponses(List<Conversation> list, UUID me) {
        List<UUID> ids = list.stream().map(Conversation::getId).toList();
        Map<UUID, List<ConversationParticipant>> members = participants.findByConversationIds(ids).stream()
                .collect(Collectors.groupingBy(p -> p.getId().conversationId()));
        Set<UUID> allUsers = members.values().stream()
                .flatMap(List::stream)
                .map(p -> p.getId().userId())
                .collect(Collectors.toSet());
        Map<UUID, UserSummary> profiles = users.findAllByIds(allUsers);

        return list.stream().map(c -> {
            List<ConversationParticipant> ps = members.getOrDefault(c.getId(), List.of());
            List<UserSummary> summaries = ps.stream()
                    .map(p -> profiles.get(p.getId().userId()))
                    .filter(Objects::nonNull)
                    .toList();
            List<ReadReceipt> receipts = ps.stream()
                    .map(p -> new ReadReceipt(p.getId().userId(), p.getLastReadSeq()))
                    .toList();
            long myRead = ps.stream()
                    .filter(p -> p.getId().userId().equals(me))
                    .mapToLong(ConversationParticipant::getLastReadSeq)
                    .findFirst().orElse(0);
            MessageResponse last = c.getLastSeq() > 0
                    ? messages.findByConversationIdAndSeq(c.getId(), c.getLastSeq())
                    .map(MessageResponse::from).orElse(null)
                    : null;
            int unread = c.getLastSeq() > myRead ? (int) messages.countUnread(c.getId(), myRead, me) : 0;
            return new ConversationResponse(c.getId(), c.getType(), summaries, last,
                    unread, receipts, c.getCreatedAt());
        }).toList();
    }

    private static final int SYNC_LIMIT = 100;

    /** Mensajes de una conversación posteriores a un seq, más una marca de si quedan más. */
    public record SyncSlice(List<MessageResponse> messages, boolean hasMore) {}

    /**
     * Mensajes con seq mayor que afterSeq, en orden ascendente (máximo 100).
     * Devuelve vacío si no participas o la conversación no existe.
     */
    @Transactional(readOnly = true)
    public Optional<SyncSlice> syncAfter(UUID me, UUID conversationId, long afterSeq) {
        if (afterSeq < 0) {
            throw new ConversationException(Reason.INVALID, "afterSeq no puede ser negativo");
        }
        if (!participants.existsById(new ParticipantId(conversationId, me))) {
            return Optional.empty();
        }
        List<Message> rows = messages.findByConversationIdAndSeqGreaterThanOrderBySeqAsc(
                conversationId, afterSeq, PageRequest.of(0, SYNC_LIMIT + 1));
        boolean hasMore = rows.size() > SYNC_LIMIT;
        List<Message> slice = hasMore ? rows.subList(0, SYNC_LIMIT) : rows;
        return Optional.of(new SyncSlice(slice.stream().map(MessageResponse::from).toList(), hasMore));
    }

    /**
     * Marca la conversación como leída hasta upToSeq. El puntero nunca retrocede.
     * Es idempotente: repetirlo o enviar un valor menor no cambia nada ni publica eventos.
     * @throws ConversationException NOT_FOUND, FORBIDDEN si no participas, INVALID si upToSeq
     *         es menor que 1 o mayor que el último mensaje existente
     */
    @Transactional
    public ReadResult markRead(UUID me, UUID conversationId, long upToSeq) {
        requireParticipant(me, conversationId);
        Conversation conversation = conversations.findById(conversationId)
                .orElseThrow(() -> new ConversationException(Reason.NOT_FOUND, "La conversación no existe"));
        if (upToSeq < 1 || upToSeq > conversation.getLastSeq()) {
            throw new ConversationException(Reason.INVALID,
                    "upToSeq debe estar entre 1 y el último mensaje de la conversación");
        }

        boolean advanced = participants.advanceLastRead(conversationId, me, upToSeq) == 1;
        long current = advanced
                ? upToSeq
                : participants.findById(new ParticipantId(conversationId, me))
                .map(ConversationParticipant::getLastReadSeq).orElse(upToSeq);

        if (advanced) {
            // Dentro de la transacción: los oyentes AFTER_COMMIT solo lo reciben si se confirma
            events.publishEvent(new ConversationRead(conversationId, me, current,
                    participants.findUserIdsByConversation(conversationId)));
        }
        return new ReadResult(conversationId, current, advanced);
    }

    /** Ids de los participantes. Exige que quien pregunta sea uno de ellos. */
    @Transactional(readOnly = true)
    public List<UUID> participantIds(UUID me, UUID conversationId) {
        requireParticipant(me, conversationId);
        return participants.findUserIdsByConversation(conversationId);
    }
}