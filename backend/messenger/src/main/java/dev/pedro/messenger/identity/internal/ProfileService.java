package dev.pedro.messenger.identity.internal;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class ProfileService {

    private static final int MAX_DISPLAY_NAME = 50;
    private static final int MAX_PERSONAL_MESSAGE = 150;

    private final UserRepository users;

    public ProfileService(UserRepository users) {
        this.users = users;
    }

    /** Devuelve el usuario con ese id. Si ya no existe (cuenta borrada), se trata como 401. */
    @Transactional(readOnly = true)
    public User getById(UUID id) {
        return users.findById(id).orElseThrow(InvalidCredentialsException::new);
    }

    /**
     * Edita el nombre visible y/o el mensaje personal. null = sin cambios;
     * un mensaje personal vacío lo borra.
     *
     * @throws ProfileUpdateException si no se indica ningún campo o alguno no cumple las reglas
     */
    @Transactional
    public User update(UUID id, String displayName, String personalMessage) {
        if (displayName == null && personalMessage == null) {
            throw new ProfileUpdateException("Indica displayName o personalMessage");
        }
        if (displayName != null) {
            String trimmed = displayName.trim();
            if (trimmed.isEmpty() || trimmed.length() > MAX_DISPLAY_NAME) {
                throw new ProfileUpdateException("displayName debe tener entre 1 y 50 caracteres");
            }
        }
        if (personalMessage != null && personalMessage.trim().length() > MAX_PERSONAL_MESSAGE) {
            throw new ProfileUpdateException("personalMessage no puede superar los 150 caracteres");
        }

        User user = users.findById(id).orElseThrow(InvalidCredentialsException::new);
        user.updateProfile(displayName, personalMessage); // JPA guarda el cambio al confirmar la transacción
        return user;
    }
}