package dev.pedro.messenger.identity.internal;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RegistrationServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4); // coste mínimo: tests rápidos
    private final RegistrationService service = new RegistrationService(users, encoder);

    @Test
    void savesTheUserWithANormalizedEmailAndAHashedPassword() {
        when(users.saveAndFlush(any(User.class))).thenAnswer(i -> i.getArgument(0));

        User user = service.register("ana_92", "  Ana@Mail.COM ", "supersecreta1", "  Ana ");

        assertThat(user.getEmail()).isEqualTo("ana@mail.com");
        assertThat(user.getDisplayName()).isEqualTo("Ana");
        assertThat(user.getPasswordHash()).isNotEqualTo("supersecreta1");
        assertThat(encoder.matches("supersecreta1", user.getPasswordHash())).isTrue();
    }

    @Test
    void rejectsADuplicatedUsername() {
        when(users.existsByUsername("ana_92")).thenReturn(true);

        assertThatThrownBy(() -> service.register("ana_92", "ana@mail.com", "supersecreta1", "Ana"))
                .isInstanceOf(AccountConflictException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void rejectsADuplicatedEmailIgnoringCase() {
        when(users.existsByEmail("ana@mail.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register("otra", "ANA@mail.com", "supersecreta1", "Ana"))
                .isInstanceOf(AccountConflictException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void aUniqueViolationFromTheDatabaseBecomesAConflict() {
        // Dos registros simultáneos: los dos pasan las comprobaciones y el índice único decide
        when(users.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException("duplicado"));

        assertThatThrownBy(() -> service.register("ana_92", "ana@mail.com", "supersecreta1", "Ana"))
                .isInstanceOf(AccountConflictException.class);
    }
}