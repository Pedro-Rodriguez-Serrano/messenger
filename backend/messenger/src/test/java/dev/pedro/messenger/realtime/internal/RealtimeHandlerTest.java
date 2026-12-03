package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.conversations.MessageView;
import dev.pedro.messenger.conversations.Messaging;
import dev.pedro.messenger.conversations.MessagingException;
import dev.pedro.messenger.conversations.MessagingException.Reason;
import dev.pedro.messenger.conversations.SendResult;
import dev.pedro.messenger.conversations.ReadResult;
import dev.pedro.messenger.presence.ChosenStatus;
import dev.pedro.messenger.presence.Presence;
import dev.pedro.messenger.presence.PresenceSnapshot;
import dev.pedro.messenger.presence.PresenceStatus;
import org.springframework.web.socket.CloseStatus;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class RealtimeHandlerTest {

    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final ConnectionRegistry registry = new ConnectionRegistry();
    private final Messaging messaging = mock(Messaging.class);
    private final Presence presence = mock(Presence.class);
    private final TypingLimiter typing = new TypingLimiter();
    private final MessageRateLimiter limiter = new MessageRateLimiter();
    private final BuzzLimiter buzz = new BuzzLimiter();
    private final RealtimeHandler handler = new RealtimeHandler(registry, new EventSender(mapper),
            limiter, new OriginTracker(), messaging, presence, typing, buzz, mapper);
    private final WebSocketSession session = mock(WebSocketSession.class);

    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID convId = UUID.randomUUID();
    private final UUID clientId = UUID.randomUUID();
    private final UUID requestId = UUID.randomUUID();


    @BeforeEach
    void connect() {
        when(session.getId()).thenReturn("s1");
        registry.add(new Connection(ana, session));
    }

    private void receive(String json) {
        handler.handleTextMessage(session, new TextMessage(json));
    }

    private String sendJson(String content) {
        return """
            {"v":1,"type":"message.send","id":"%s",
             "data":{"conversationId":"%s","clientId":"%s","content":"%s"}}
            """.formatted(requestId, convId, clientId, content);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> lastFrame() throws Exception {
        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(session, atLeastOnce()).sendMessage(captor.capture());
        return mapper.readValue(captor.getValue().getPayload(), Map.class);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(Map<String, Object> frame) {
        return (Map<String, Object>) frame.get("data");
    }

    @Test
    void pingGetsPong() throws Exception {
        receive("{\"v\":1,\"type\":\"ping\",\"id\":\"" + requestId + "\",\"data\":{}}");

        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("pong");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
    }

    @Test
    void unknownTypeGetsError() throws Exception {
        receive("{\"v\":1,\"type\":\"inventado\",\"id\":\"" + requestId + "\",\"data\":{}}");

        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("error");
        assertThat(data(frame).get("code")).isEqualTo("UNKNOWN_TYPE");
    }

    @Test
    void malformedJsonGetsError() throws Exception {
        receive("esto no es json");

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
    }

    @Test
    void unsupportedVersionGetsError() throws Exception {
        receive("{\"v\":2,\"type\":\"ping\",\"id\":\"" + requestId + "\",\"data\":{}}");

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
    }

    @Test
    void sendSavesAndAcknowledges() throws Exception {
        var saved = new MessageView(UUID.randomUUID(), convId, 1, ana, "text", "hola", clientId, Instant.now());
        when(messaging.send(ana, convId, clientId, "hola")).thenReturn(new SendResult(saved, false));

        receive(sendJson("hola"));

        verify(messaging).send(ana, convId, clientId, "hola");
        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("message.ack");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
        assertThat(data(frame).get("duplicate")).isEqualTo(false);
    }

    @Test
    void businessErrorsBecomeErrorFrames() throws Exception {
        when(messaging.send(any(), any(), any(), anyString()))
                .thenThrow(new MessagingException(Reason.FORBIDDEN, "No eres participante"));

        receive(sendJson("hola"));

        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("error");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
        assertThat(data(frame).get("code")).isEqualTo("FORBIDDEN");
    }

    @Test
    void blankContentIsRejectedBeforeReachingMessaging() throws Exception {
        receive(sendJson("   "));

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
        verify(messaging, never()).send(any(), any(), any(), anyString());
    }

    @Test
    void twentyFirstMessageIsRateLimited() throws Exception {
        var saved = new MessageView(UUID.randomUUID(), convId, 1, ana, "text", "hola", clientId, Instant.now());
        when(messaging.send(any(), any(), any(), anyString())).thenReturn(new SendResult(saved, false));

        for (int i = 0; i < MessageRateLimiter.MAX; i++) receive(sendJson("hola"));
        receive(sendJson("hola"));

        assertThat(data(lastFrame()).get("code")).isEqualTo("RATE_LIMITED");
        verify(messaging, times(MessageRateLimiter.MAX)).send(any(), any(), any(), anyString());
    }

    private String readJson(long upToSeq) {
        return """
            {"v":1,"type":"read.update","id":"%s",
             "data":{"conversationId":"%s","upToSeq":%d}}
            """.formatted(requestId, convId, upToSeq);
    }

    @Test
    void readUpdateAcknowledgesTheEffectivePointer() throws Exception {
        when(messaging.markRead(ana, convId, 7)).thenReturn(new ReadResult(convId, 9, false));

        receive(readJson(7));

        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("read.ack");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
        assertThat(((Number) data(frame).get("upToSeq")).longValue()).isEqualTo(9);
    }

    @Test
    void readUpdateWithInvalidSeqIsRejectedBeforeReachingMessaging() throws Exception {
        receive(readJson(0));

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
        verify(messaging, never()).markRead(any(), any(), anyLong());
    }

    @Test
    void readUpdateBusinessErrorsBecomeErrorFrames() throws Exception {
        when(messaging.markRead(any(), any(), anyLong()))
                .thenThrow(new MessagingException(Reason.FORBIDDEN, "No eres participante"));

        receive(readJson(3));

        assertThat(data(lastFrame()).get("code")).isEqualTo("FORBIDDEN");
    }

    private static TextMessage containing(String... fragments) {
        return argThat(m -> Arrays.stream(fragments).allMatch(f -> m.getPayload().contains(f)));
    }

    private WebSocketSession connectPepe() {
        WebSocketSession pepeSession = mock(WebSocketSession.class);
        when(pepeSession.getId()).thenReturn("p1");
        registry.add(new Connection(pepe, pepeSession));
        return pepeSession;
    }

    private String typingJson(String type) {
        return "{\"v\":1,\"type\":\"" + type + "\",\"data\":{\"conversationId\":\"" + convId + "\"}}";
    }

    // ---------- presencia ----------

    @Test
    void openingAConnectionAnnouncesPresenceAndSendsTheSnapshot() throws Exception {
        WebSocketSession fresh = mock(WebSocketSession.class);
        when(fresh.getId()).thenReturn("s2");
        when(fresh.getAttributes()).thenReturn(Map.of("userId", ana));
        when(presence.snapshotFor(ana)).thenReturn(new PresenceSnapshot(ChosenStatus.ONLINE, Map.of()));

        handler.afterConnectionEstablished(fresh);

        verify(presence).connected(ana, "s2");
        verify(fresh).sendMessage(containing("\"type\":\"presence.snapshot\""));
        assertThat(registry.get("s2")).isNotNull();
    }

    @Test
    void closingAConnectionTellsPresence() {
        handler.afterConnectionClosed(session, CloseStatus.NORMAL);

        verify(presence).disconnected(ana, "s1");
        assertThat(registry.get("s1")).isNull();
    }

    @Test
    void presenceUpdateChangesTheStatusAndAcknowledges() throws Exception {
        receive("{\"v\":1,\"type\":\"presence.update\",\"id\":\"" + requestId
                + "\",\"data\":{\"status\":\"busy\"}}");

        verify(presence).setStatus(ana, ChosenStatus.BUSY);
        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("presence.ack");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
        assertThat(data(frame).get("status")).isEqualTo("busy");
    }

    @Test
    void presenceUpdateRejectsAnUnknownStatus() throws Exception {
        receive("{\"v\":1,\"type\":\"presence.update\",\"id\":\"" + requestId
                + "\",\"data\":{\"status\":\"dormido\"}}");

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
        verify(presence, never()).setStatus(any(), any());
    }

    @Test
    void presenceSyncReturnsTheSnapshotWithTheRequestId() throws Exception {
        when(presence.snapshotFor(ana)).thenReturn(
                new PresenceSnapshot(ChosenStatus.AWAY, Map.of(pepe, PresenceStatus.ONLINE)));

        receive("{\"v\":1,\"type\":\"presence.sync\",\"id\":\"" + requestId + "\",\"data\":{}}");

        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("presence.snapshot");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
        assertThat(data(frame).get("own")).isEqualTo("away");
        assertThat((List<?>) data(frame).get("presences")).hasSize(1);
    }

    // ---------- está escribiendo ----------

    @Test
    void typingIsRelayedToTheOtherParticipantsOnly() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId)).thenReturn(List.of(ana, pepe));

        receive(typingJson("typing.start"));

        verify(pepeSession).sendMessage(containing("\"type\":\"typing\"", "\"active\":true"));
        verify(session, never()).sendMessage(any());
    }

    @Test
    void typingStopIsRelayedAsInactive() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId)).thenReturn(List.of(ana, pepe));

        receive(typingJson("typing.stop"));

        verify(pepeSession).sendMessage(containing("\"type\":\"typing\"", "\"active\":false"));
    }

    @Test
    void typingFromANonParticipantIsIgnoredWithoutAnError() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId))
                .thenThrow(new MessagingException(Reason.FORBIDDEN, "No eres participante"));

        receive(typingJson("typing.start"));

        verify(pepeSession, never()).sendMessage(any());
        verify(session, never()).sendMessage(any()); // ni siquiera un error para quien lo envió
    }

    @Test
    void typingStartIsRateLimitedSilently() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId)).thenReturn(List.of(ana, pepe));

        receive(typingJson("typing.start"));
        receive(typingJson("typing.start"));

        verify(pepeSession, times(1)).sendMessage(any());
    }

    // ---------- zumbido ----------

    private String buzzJson() {
        return "{\"v\":1,\"type\":\"buzz.send\",\"id\":\"" + requestId
                + "\",\"data\":{\"conversationId\":\"" + convId + "\"}}";
    }

    @Test
    void buzzIsRelayedToTheOtherParticipantsAndAcknowledged() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId)).thenReturn(List.of(ana, pepe));

        receive(buzzJson());

        verify(pepeSession).sendMessage(containing("\"type\":\"buzz\"", "\"userId\":\"" + ana + "\""));
        verify(session, times(1)).sendMessage(any()); // quien lo envía solo recibe el ack
        var frame = lastFrame();
        assertThat(frame.get("type")).isEqualTo("buzz.ack");
        assertThat(frame.get("replyTo")).isEqualTo(requestId.toString());
    }

    @Test
    void buzzFromANonParticipantIsRejected() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId))
                .thenThrow(new MessagingException(Reason.FORBIDDEN, "No eres participante"));

        receive(buzzJson());

        assertThat(data(lastFrame()).get("code")).isEqualTo("FORBIDDEN");
        verify(pepeSession, never()).sendMessage(any());
    }

    @Test
    void secondBuzzRightAfterIsRateLimited() throws Exception {
        WebSocketSession pepeSession = connectPepe();
        when(messaging.participants(ana, convId)).thenReturn(List.of(ana, pepe));

        receive(buzzJson());
        receive(buzzJson());

        assertThat(data(lastFrame()).get("code")).isEqualTo("RATE_LIMITED");
        verify(pepeSession, times(1)).sendMessage(any());
    }

    @Test
    void buzzWithoutAConversationIsInvalid() throws Exception {
        receive("{\"v\":1,\"type\":\"buzz.send\",\"id\":\"" + requestId + "\",\"data\":{}}");

        assertThat(data(lastFrame()).get("code")).isEqualTo("INVALID");
        verify(messaging, never()).participants(any(), any());
    }
}