package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.conversations.ConversationCreated;
import dev.pedro.messenger.conversations.ConversationView;
import dev.pedro.messenger.conversations.MessageSaved;
import dev.pedro.messenger.conversations.MessageView;
import dev.pedro.messenger.conversations.ConversationRead;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class MessagePusherTest {

    private final ConnectionRegistry registry = new ConnectionRegistry();
    private final OriginTracker origin = new OriginTracker();
    private final MessagePusher pusher =
            new MessagePusher(registry, new EventSender(JsonMapper.builder().build()), origin);

    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID luis = UUID.randomUUID();
    private final UUID convId = UUID.randomUUID();

    private WebSocketSession connect(UUID user, String sessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(sessionId);
        registry.add(new Connection(user, session));
        return session;
    }

    private static TextMessage ofType(String type) {
        return argThat(m -> m instanceof TextMessage t
                && t.getPayload().contains("\"type\":\"" + type + "\""));
    }

    @Test
    void messageNewSkipsTheSendingConnectionButReachesEveryoneElse() throws Exception {
        WebSocketSession anaSender = connect(ana, "a1");
        WebSocketSession anaOtherTab = connect(ana, "a2");
        WebSocketSession pepeTab = connect(pepe, "p1");
        WebSocketSession stranger = connect(luis, "l1");
        var message = new MessageView(UUID.randomUUID(), convId, 1, ana, "text", "hola",
                UUID.randomUUID(), Instant.now());

        origin.set("a1");
        pusher.onMessageSaved(new MessageSaved(message, List.of(ana, pepe)));
        origin.clear();

        verify(anaSender, never()).sendMessage(any());
        verify(anaOtherTab).sendMessage(ofType("message.new"));
        verify(pepeTab).sendMessage(ofType("message.new"));
        verify(stranger, never()).sendMessage(any());
    }

    @Test
    void conversationNewReachesEveryConnectionOfBothParticipants() throws Exception {
        WebSocketSession anaTab1 = connect(ana, "a1");
        WebSocketSession anaTab2 = connect(ana, "a2");
        WebSocketSession pepeTab = connect(pepe, "p1");
        WebSocketSession stranger = connect(luis, "l1");
        var view = new ConversationView(convId, "direct", List.of(), null, 0, List.of(), Instant.now());

        pusher.onConversationCreated(new ConversationCreated(view, List.of(ana, pepe)));

        verify(anaTab1).sendMessage(ofType("conversation.new"));
        verify(anaTab2).sendMessage(ofType("conversation.new"));
        verify(pepeTab).sendMessage(ofType("conversation.new"));
        verify(stranger, never()).sendMessage(any());
    }

    @Test
    void readEventSkipsTheOriginButReachesOtherTabsAndParticipants() throws Exception {
        WebSocketSession origin1 = connect(ana, "a1");
        WebSocketSession anaOtherTab = connect(ana, "a2");
        WebSocketSession pepeTab = connect(pepe, "p1");
        WebSocketSession stranger = connect(luis, "l1");

        origin.set("a1");
        pusher.onConversationRead(new ConversationRead(convId, ana, 7, List.of(ana, pepe)));
        origin.clear();

        verify(origin1, never()).sendMessage(any());
        verify(anaOtherTab).sendMessage(ofType("read"));
        verify(pepeTab).sendMessage(ofType("read"));
        verify(stranger, never()).sendMessage(any());
    }
}