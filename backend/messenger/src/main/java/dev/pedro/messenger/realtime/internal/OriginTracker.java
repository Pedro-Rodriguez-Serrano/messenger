package dev.pedro.messenger.realtime.internal;

import org.springframework.stereotype.Component;

/**
 * Apunta qué conexión está enviando un mensaje, para no devolverle su propio message.new.
 * Funciona porque el oyente AFTER_COMMIT se ejecuta de forma síncrona, en el mismo hilo.
 */
@Component
class OriginTracker {

    private final ThreadLocal<String> current = new ThreadLocal<>();

    void set(String connectionId) { current.set(connectionId); }
    String get() { return current.get(); }
    void clear() { current.remove(); }
}