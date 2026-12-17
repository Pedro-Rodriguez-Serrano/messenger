package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.Optional;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProfileServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final ProfileService service = new ProfileService(users);
    private final UUID id = UUID.randomUUID();
    private final User ana = new User("ana_92", "ana@mail.com", "hash", "Ana");

    @BeforeEach
    void anaExists() {
        when(users.findById(id)).thenReturn(Optional.of(ana));
    }

    @Test
    void updatesTheDisplayNameAndTrimsIt() {
        service.update(id, "  ~*Ana*~ ", null);

        assertThat(ana.getDisplayName()).isEqualTo("~*Ana*~");
    }

    @Test
    void updatesThePersonalMessageWithoutTouchingTheName() {
        service.update(id, null, " De vacaciones ");

        assertThat(ana.getPersonalMessage()).isEqualTo("De vacaciones");
        assertThat(ana.getDisplayName()).isEqualTo("Ana");
    }

    @Test
    void anEmptyPersonalMessageClearsIt() {
        service.update(id, null, "De vacaciones");
        service.update(id, null, "");

        assertThat(ana.getPersonalMessage()).isNull();
    }

    @Test
    void aMissingFieldIsLeftAlone() {
        service.update(id, null, "Hola");
        service.update(id, "Nuevo", null);

        assertThat(ana.getDisplayName()).isEqualTo("Nuevo");
        assertThat(ana.getPersonalMessage()).isEqualTo("Hola");
    }

    @Test
    void atLeastOneFieldIsRequired() {
        assertThatThrownBy(() -> service.update(id, null, null))
                .isInstanceOf(ProfileUpdateException.class);
    }

    @Test
    void aBlankDisplayNameIsRejected() {
        assertThatThrownBy(() -> service.update(id, "   ", null))
                .isInstanceOf(ProfileUpdateException.class);
        assertThat(ana.getDisplayName()).isEqualTo("Ana");
    }

    @Test
    void tooLongValuesAreRejected() {
        assertThatThrownBy(() -> service.update(id, "x".repeat(51), null))
                .isInstanceOf(ProfileUpdateException.class);
        assertThatThrownBy(() -> service.update(id, null, "x".repeat(151)))
                .isInstanceOf(ProfileUpdateException.class);
    }

    @Test
    void anUnknownUserIsTreatedAsUnauthorized() {
        assertThatThrownBy(() -> service.update(UUID.randomUUID(), "Nuevo", null))
                .isInstanceOf(InvalidCredentialsException.class);
    }
}