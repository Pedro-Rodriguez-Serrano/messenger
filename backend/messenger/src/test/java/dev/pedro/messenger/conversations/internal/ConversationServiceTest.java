package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import dev.pedro.messenger.conversations.ConversationCreated;
import dev.pedro.messenger.conversations.internal.ConversationException.Reason;
import dev.pedro.messenger.identity.UserDirectory;
import dev.pedro.messenger.identity.UserSummary;
import dev.pedro.messenger.conversations.ConversationRead;
import dev.pedro.messenger.conversations.ReadReceipt;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import org.springframework.context.ApplicationEventPublisher;
import dev.pedro.messenger.conversations.MessageSaved;

class ConversationServiceTest {

    private final ConversationRepository conversations = mock(ConversationRepository.class);
    private final ParticipantRepository participants = mock(ParticipantRepository.class);
    private final MessageRepository messages = mock(MessageRepository.class);
    private final UserDirectory users = mock(UserDirectory.class);
    private final ContactDirectory contacts = mock(ContactDirectory.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ConversationService service =
            new ConversationService(conversations, participants, messages, users, contacts, events);

    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID convId = UUID.randomUUID();

    private UserSummary summary(UUID id, String name) {
        return new UserSummary(id, name, name, null, null);
    }

    private Conversation conversation(long lastSeq) {
        Conversation c = new Conversation();
        ReflectionTestUtils.setField(c, "id", convId);
        ReflectionTestUtils.setField(c, "type", "direct");
        ReflectionTestUtils.setField(c, "lastSeq", lastSeq);
        return c;
    }

    private ConversationParticipant participant(UUID user, long lastRead) {
        ConversationParticipant p = new ConversationParticipant(convId, user);
        ReflectionTestUtils.setField(p, "lastReadSeq", lastRead);
        return p;
    }

    private void participantScenario(long lastSeq) {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(conversations.findById(convId)).thenReturn(Optional.of(conversation(lastSeq)));
    }

    private Message message(long seq) {
        return new Message(convId, seq, ana, "texto " + seq, UUID.randomUUID());
    }

    private void assertReason(Runnable action, Reason expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ConversationException.class,
                        e -> assertThat(e.reason()).isEqualTo(expected));
    }

    /** Escenario común: existe el otro usuario, son amigos y el chat se puede cargar. */
    private void friendsScenario(int insertResult) {
        when(users.findAllByIds(any())).thenReturn(Map.of(ana, summary(ana, "ana"), pepe, summary(pepe, "pepe")));
        when(contacts.areFriends(any(), any())).thenReturn(true);
        when(conversations.insertDirectIfAbsent(any(), any())).thenReturn(insertResult);
        when(conversations.findByDirectKey(any())).thenReturn(Optional.of(conversation(0)));
    }

    // ---------- abrir conversación ----------

    @Test
    void cannotOpenConversationWithYourself() {
        assertReason(() -> service.openDirect(ana, ana), Reason.INVALID);
    }

    @Test
    void cannotOpenConversationWithUnknownUser() {
        when(users.findAllByIds(any())).thenReturn(Map.of());
        assertReason(() -> service.openDirect(ana, pepe), Reason.NOT_FOUND);
    }

    @Test
    void cannotOpenConversationWithNonFriend() {
        when(users.findAllByIds(any())).thenReturn(Map.of(pepe, summary(pepe, "pepe")));
        when(contacts.areFriends(ana, pepe)).thenReturn(false);

        assertReason(() -> service.openDirect(ana, pepe), Reason.FORBIDDEN);
        verify(conversations, never()).insertDirectIfAbsent(any(), any());
    }

    @Test
    void createsConversationWithTwoParticipants() {
        friendsScenario(1);

        var result = service.openDirect(ana, pepe);

        assertThat(result.created()).isTrue();
        verify(participants, times(2)).save(any(ConversationParticipant.class));
        verify(events).publishEvent(any(ConversationCreated.class));
    }

    @Test
    void reusesExistingConversationWithoutDuplicating() {
        friendsScenario(0);

        var result = service.openDirect(ana, pepe);

        assertThat(result.created()).isFalse();
        verify(participants, never()).save(any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void directKeyIsTheSameRegardlessOfWhoOpens() {
        friendsScenario(0);

        service.openDirect(ana, pepe);
        service.openDirect(pepe, ana);

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(conversations, times(2)).insertDirectIfAbsent(any(), keys.capture());
        assertThat(keys.getAllValues().get(0)).isEqualTo(keys.getAllValues().get(1));
    }

    // ---------- enviar ----------

    @Test
    void nonParticipantCannotSend() {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(false);

        assertReason(() -> service.send(ana, convId, UUID.randomUUID(), "hola"), Reason.FORBIDDEN);
        verify(messages, never()).saveAndFlush(any());
    }

    @Test
    void messageGetsTheNextCorrelativeSeq() {
        Conversation conv = conversation(4);
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(conversations.findByIdForUpdate(convId)).thenReturn(Optional.of(conv));
        when(messages.findBySenderIdAndClientId(any(), any())).thenReturn(Optional.empty());
        when(messages.saveAndFlush(any(Message.class))).thenAnswer(i -> i.getArgument(0));

        var result = service.send(ana, convId, UUID.randomUUID(), "hola");

        assertThat(result.created()).isTrue();
        assertThat(result.value().seq()).isEqualTo(5);
        assertThat(conv.getLastSeq()).isEqualTo(5);
        verify(events).publishEvent(any(MessageSaved.class));
    }

    @Test
    void resendWithSameClientIdDoesNotDuplicate() {
        UUID clientId = UUID.randomUUID();
        Message original = new Message(convId, 7, ana, "hola", clientId);
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(conversations.findByIdForUpdate(convId)).thenReturn(Optional.of(conversation(7)));
        when(messages.findBySenderIdAndClientId(ana, clientId)).thenReturn(Optional.of(original));

        var result = service.send(ana, convId, clientId, "hola");

        assertThat(result.created()).isFalse();
        assertThat(result.value().seq()).isEqualTo(7);
        verify(messages, never()).saveAndFlush(any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void sameClientIdInAnotherConversationIsConflict() {
        UUID clientId = UUID.randomUUID();
        Message inOtherConversation = new Message(UUID.randomUUID(), 1, ana, "hola", clientId);
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(conversations.findByIdForUpdate(convId)).thenReturn(Optional.of(conversation(3)));
        when(messages.findBySenderIdAndClientId(ana, clientId)).thenReturn(Optional.of(inOtherConversation));

        assertReason(() -> service.send(ana, convId, clientId, "hola"), Reason.CONFLICT);
    }

    // ---------- historial ----------

    @Test
    void nonParticipantCannotReadHistory() {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(false);

        assertReason(() -> service.listMessages(ana, convId, null, 50), Reason.FORBIDDEN);
    }

    @Test
    void historyReportsNextCursorWhenThereIsMore() {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        // limit = 2 -> se piden 3; llegan 3, así que hay otra página
        when(messages.findByConversationIdOrderBySeqDesc(eq(convId), any(Pageable.class)))
                .thenReturn(List.of(message(10), message(9), message(8)));

        var page = service.listMessages(ana, convId, null, 2);

        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isEqualTo(9);
    }

    @Test
    void lastPageHasNoCursor() {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(messages.findByConversationIdAndSeqLessThanOrderBySeqDesc(eq(convId), eq(9L), any(Pageable.class)))
                .thenReturn(List.of(message(8), message(7)));

        var page = service.listMessages(ana, convId, 9L, 2);

        assertThat(page.items()).hasSize(2);
        assertThat(page.nextCursor()).isNull();
    }

    @Test
    void rejectsInvalidLimit() {
        assertReason(() -> service.listMessages(ana, convId, null, 0), Reason.INVALID);
        assertReason(() -> service.listMessages(ana, convId, null, 101), Reason.INVALID);
    }

    @Test
    void syncReturnsOnlyMessagesAfterTheCursor() {
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(true);
        when(messages.findByConversationIdAndSeqGreaterThanOrderBySeqAsc(eq(convId), eq(5L), any(Pageable.class)))
                .thenReturn(List.of(message(6), message(7)));

        var slice = service.syncAfter(ana, convId, 5).orElseThrow();

        assertThat(slice.messages()).extracting(MessageResponse::seq).containsExactly(6L, 7L);
        assertThat(slice.hasMore()).isFalse();
    }

    @Test
    void syncOmitsConversationsWhereYouDoNotParticipate() {
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(false);

        assertThat(service.syncAfter(ana, convId, 0)).isEmpty();
        verify(messages, never()).findByConversationIdAndSeqGreaterThanOrderBySeqAsc(any(), anyLong(), any());
    }

    // ---------- visto ----------

    @Test
    void markReadAdvancesThePointerAndPublishesAnEvent() {
        participantScenario(10);
        when(participants.advanceLastRead(convId, ana, 7)).thenReturn(1);

        var result = service.markRead(ana, convId, 7);

        assertThat(result.advanced()).isTrue();
        assertThat(result.lastReadSeq()).isEqualTo(7);
        verify(events).publishEvent(any(ConversationRead.class));
    }

    @Test
    void markReadNeverMovesBackwards() {
        participantScenario(10);
        when(participants.advanceLastRead(convId, ana, 3)).thenReturn(0);
        when(participants.findById(new ParticipantId(convId, ana)))
                .thenReturn(Optional.of(participant(ana, 9)));

        var result = service.markRead(ana, convId, 3);

        assertThat(result.advanced()).isFalse();
        assertThat(result.lastReadSeq()).isEqualTo(9);
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void markReadRejectsASeqThatDoesNotExist() {
        participantScenario(10);

        assertReason(() -> service.markRead(ana, convId, 11), Reason.INVALID);
        assertReason(() -> service.markRead(ana, convId, 0), Reason.INVALID);
        verify(participants, never()).advanceLastRead(any(), any(), anyLong());
    }

    @Test
    void nonParticipantCannotMarkRead() {
        when(conversations.existsById(convId)).thenReturn(true);
        when(participants.existsById(new ParticipantId(convId, ana))).thenReturn(false);

        assertReason(() -> service.markRead(ana, convId, 1), Reason.FORBIDDEN);
    }

    @Test
    void listIncludesUnreadCountAndReadReceipts() {
        when(participants.findConversationIdsByUser(ana)).thenReturn(List.of(convId));
        when(conversations.findAllById(any())).thenReturn(List.of(conversation(5)));
        when(participants.findByConversationIds(any()))
                .thenReturn(List.of(participant(ana, 2), participant(pepe, 5)));
        when(users.findAllByIds(any()))
                .thenReturn(Map.of(ana, summary(ana, "ana"), pepe, summary(pepe, "pepe")));
        when(messages.countUnread(convId, 2L, ana)).thenReturn(3L);

        var response = service.listMine(ana).get(0);

        assertThat(response.unreadCount()).isEqualTo(3);
        assertThat(response.readReceipts()).extracting(ReadReceipt::lastReadSeq)
                .containsExactlyInAnyOrder(2L, 5L);
    }
}