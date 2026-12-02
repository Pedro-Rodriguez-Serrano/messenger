package dev.pedro.messenger.realtime.internal;

import dev.pedro.messenger.presence.ChosenStatus;
import dev.pedro.messenger.presence.PresenceChanged;
import dev.pedro.messenger.presence.PresenceStatus;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.json.JsonMapper;
import java.util.Arrays;
import java.util.Set;
import java.util.UUID;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

class PresencePusherTest {

    private final ConnectionRegistry registry = new ConnectionRegistry();
    private final PresencePusher pusher =
            new PresencePusher(registry, new EventSender(JsonMapper.builder().build()));

    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID luis = UUID.randomUUID();

    private WebSocketSession connect(UUID user, String sessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(sessionId);
        registry.add(new Connection(user, session));
        return session;
    }

    private static TextMessage containing(String... fragments) {
        return argThat(m -> Arrays.stream(fragments).allMatch(f -> m.getPayload().contains(f)));
    }

    @Test
    void friendsSeeTheVisibleStatusAndOwnTabsSeeTheChosenOne() throws Exception {
        WebSocketSession anaTab1 = connect(ana, "a1");
        WebSocketSession anaTab2 = connect(ana, "a2");
        WebSocketSession pepeTab = connect(pepe, "p1");
        WebSocketSession stranger = connect(luis, "l1"); // no es amigo

        pusher.onPresenceChanged(new PresenceChanged(ana, PresenceStatus.OFFLINE,
                ChosenStatus.INVISIBLE, Set.of(pepe)));

        verify(pepeTab).sendMessage(containing("\"type\":\"presence\"", "\"status\":\"offline\""));
        verify(anaTab1).sendMessage(containing("\"type\":\"presence\"", "\"status\":\"invisible\""));
        verify(anaTab2).sendMessage(containing("\"type\":\"presence\"", "\"status\":\"invisible\""));
        verify(stranger, never()).sendMessage(any());
    }
}