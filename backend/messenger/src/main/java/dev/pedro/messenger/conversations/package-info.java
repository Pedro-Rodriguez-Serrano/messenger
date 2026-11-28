/**
 * Módulo de conversaciones y mensajes.
 * Depende de la API pública de identity (datos de usuario) y de contacts (¿son amigos?).
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = {"identity", "contacts"})
package dev.pedro.messenger.conversations;