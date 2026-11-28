package dev.pedro.messenger.realtime.internal;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.WebSocketSession;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConnectionRegistryTest {

    private final ConnectionRegistry registry = new ConnectionRegistry();
    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();

    private Connection connection(UUID user, String sessionId) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(sessionId);
        return new Connection(user, session);
    }

    @Test
    void sixthConnectionEvictsTheOldest() {
        for (int i = 1; i <= 5; i++) {
            assertThat(registry.add(connection(ana, "s" + i))).isEmpty();
        }

        var evicted = registry.add(connection(ana, "s6"));

        assertThat(evicted).hasSize(1);
        assertThat(evicted.get(0).id()).isEqualTo("s1");
        assertThat(registry.of(ana)).hasSize(5);
        assertThat(registry.get("s1")).isNull();
    }

    @Test
    void removingTheLastConnectionForgetsTheUser() {
        registry.add(connection(ana, "s1"));

        registry.remove("s1");

        assertThat(registry.of(ana)).isEmpty();
        assertThat(registry.get("s1")).isNull();
    }

    @Test
    void usersHaveIndependentLimits() {
        for (int i = 1; i <= 5; i++) registry.add(connection(ana, "a" + i));

        assertThat(registry.add(connection(pepe, "p1"))).isEmpty();
        assertThat(registry.of(pepe)).hasSize(1);
    }
}