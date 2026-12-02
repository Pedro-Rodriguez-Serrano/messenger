package dev.pedro.messenger.presence.internal;

import dev.pedro.messenger.contacts.ContactDirectory;
import dev.pedro.messenger.presence.ChosenStatus;
import dev.pedro.messenger.presence.PresenceChanged;
import dev.pedro.messenger.presence.PresenceStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class PresenceServiceTest {

    private final TestClock clock = new TestClock();
    private final ContactDirectory contacts = mock(ContactDirectory.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final PresenceService service = new PresenceService(contacts, clock, publisher);

    private final UUID ana = UUID.randomUUID();
    private final UUID pepe = UUID.randomUUID();
    private final UUID luis = UUID.randomUUID();

    @BeforeEach
    void friends() {
        when(contacts.friendIds(ana)).thenReturn(Set.of(pepe));
        when(contacts.friendIds(pepe)).thenReturn(Set.of(ana));
    }

    private List<PresenceChanged> sent() {
        ArgumentCaptor<PresenceChanged> captor = ArgumentCaptor.forClass(PresenceChanged.class);
        verify(publisher, atLeast(0)).publishEvent(captor.capture());
        return captor.getAllValues();
    }

    @Test
    void firstConnectionAnnouncesOnlineToFriends() {
        service.connected(ana, "c1");

        var events = sent();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).userId()).isEqualTo(ana);
        assertThat(events.get(0).status()).isEqualTo(PresenceStatus.ONLINE);
        assertThat(events.get(0).audience()).containsExactly(pepe);
    }

    @Test
    void secondConnectionDoesNotAnnounceAgain() {
        service.connected(ana, "c1");
        service.connected(ana, "c2");

        assertThat(sent()).hasSize(1);
    }

    @Test
    void closingOneTabKeepsTheUserOnline() {
        service.connected(ana, "c1");
        service.connected(ana, "c2");
        service.disconnected(ana, "c1");
        clock.advance(Duration.ofSeconds(10));
        service.sweep();

        assertThat(sent()).hasSize(1);
    }

    @Test
    void lastDisconnectWaitsForTheGracePeriod() {
        service.connected(ana, "c1");
        service.disconnected(ana, "c1");

        clock.advance(Duration.ofSeconds(4));
        service.sweep();
        assertThat(sent()).hasSize(1); // solo el ONLINE inicial

        clock.advance(Duration.ofSeconds(2));
        service.sweep();
        var events = sent();
        assertThat(events).hasSize(2);
        assertThat(events.get(1).status()).isEqualTo(PresenceStatus.OFFLINE);
    }

    @Test
    void reconnectingWithinTheGracePeriodDoesNotFlicker() {
        service.connected(ana, "c1");
        service.disconnected(ana, "c1");
        clock.advance(Duration.ofSeconds(3));
        service.connected(ana, "c2");
        clock.advance(Duration.ofSeconds(10));
        service.sweep();

        assertThat(sent()).hasSize(1);
    }

    @Test
    void choosingBusyAnnouncesBusy() {
        service.connected(ana, "c1");
        service.setStatus(ana, ChosenStatus.BUSY);

        var events = sent();
        assertThat(events).hasSize(2);
        assertThat(events.get(1).status()).isEqualTo(PresenceStatus.BUSY);
        assertThat(events.get(1).chosen()).isEqualTo(ChosenStatus.BUSY);
    }

    @Test
    void invisibleLooksOfflineToFriendsButKeepsTheChosenStatus() {
        service.connected(ana, "c1");
        service.setStatus(ana, ChosenStatus.INVISIBLE);

        var last = sent().get(1);
        assertThat(last.status()).isEqualTo(PresenceStatus.OFFLINE);
        assertThat(last.chosen()).isEqualTo(ChosenStatus.INVISIBLE);
    }

    @Test
    void changingStatusWithoutAConnectionIsIgnored() {
        service.setStatus(ana, ChosenStatus.BUSY);

        assertThat(sent()).isEmpty();
    }

    @Test
    void snapshotShowsOnlyConnectedVisibleFriendsAndOwnStatus() {
        when(contacts.friendIds(ana)).thenReturn(Set.of(pepe, luis));
        service.connected(ana, "a1");
        service.connected(pepe, "p1"); // luis no está conectado
        service.setStatus(ana, ChosenStatus.AWAY);

        var snapshot = service.snapshotFor(ana);

        assertThat(snapshot.own()).isEqualTo(ChosenStatus.AWAY);
        assertThat(snapshot.friends()).isEqualTo(Map.of(pepe, PresenceStatus.ONLINE));
    }

    @Test
    void snapshotHidesInvisibleFriends() {
        service.connected(ana, "a1");
        service.connected(pepe, "p1");
        service.setStatus(pepe, ChosenStatus.INVISIBLE);

        assertThat(service.snapshotFor(ana).friends()).isEmpty();
    }

    @Test
    void chosenStatusIsForgottenAfterLeavingForGood() {
        service.connected(ana, "c1");
        service.setStatus(ana, ChosenStatus.BUSY);
        service.disconnected(ana, "c1");
        clock.advance(Duration.ofSeconds(6));
        service.sweep();

        service.connected(ana, "c2");

        assertThat(service.snapshotFor(ana).own()).isEqualTo(ChosenStatus.ONLINE);
    }
}