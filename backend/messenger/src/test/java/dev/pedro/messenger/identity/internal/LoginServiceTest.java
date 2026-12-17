package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LoginServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = spy(new BCryptPasswordEncoder(4));
    private final LoginService service = new LoginService(users, encoder);
    private User ana;

    @BeforeEach
    void anaExists() {
        ana = new User("ana_92", "ana@mail.com", encoder.encode("supersecreta1"), "Ana");
        when(users.findByUsername("ana_92")).thenReturn(Optional.of(ana));
        when(users.findByEmail("ana@mail.com")).thenReturn(Optional.of(ana));
    }

    @Test
    void logsInWithTheUsername() {
        assertThat(service.login("ana_92", "supersecreta1")).isSameAs(ana);
    }

    @Test
    void logsInWithTheEmailIgnoringCaseAndSpaces() {
        assertThat(service.login("  ANA@Mail.com ", "supersecreta1")).isSameAs(ana);
    }

    @Test
    void aWrongPasswordIsRejected() {
        assertThatThrownBy(() -> service.login("ana_92", "incorrecta1"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void anUnknownUserIsRejectedWithTheSameErrorAndStillSpendsHashingTime() {
        assertThatThrownBy(() -> service.login("fantasma", "cualquiera1"))
                .isInstanceOf(InvalidCredentialsException.class);

        // Se compara contra un hash falso para que tarde lo mismo que con un usuario real
        verify(encoder).matches(eq("cualquiera1"), anyString());
    }
}