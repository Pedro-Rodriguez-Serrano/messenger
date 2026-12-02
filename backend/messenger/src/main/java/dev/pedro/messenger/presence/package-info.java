/**
 * Presencia: quién está conectado y con qué estado. Todo vive en memoria.
 * Solo puede depender de la API pública de contacts (¿quiénes son mis amigos?).
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = "contacts")
package dev.pedro.messenger.presence;