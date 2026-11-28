package dev.pedro.messenger.contacts;

import java.util.UUID;

/** API pública del módulo contacts para el resto de módulos. */
public interface ContactDirectory {

    /** true si existe una amistad aceptada entre los dos usuarios, sin importar quién la inició. */
    boolean areFriends(UUID a, UUID b);
}