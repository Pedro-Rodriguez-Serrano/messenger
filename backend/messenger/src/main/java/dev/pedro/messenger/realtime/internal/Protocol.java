package dev.pedro.messenger.realtime.internal;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.web.socket.CloseStatus;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Constantes y formas JSON del protocolo. Ver docs/api/realtime-events.md. */
final class Protocol {

    static final int VERSION = 1;
    static final int MAX_FRAME_BYTES = 8 * 1024;
    static final int MAX_CONTENT_CHARS = 2000;
    static final int MAX_SYNC_CONVERSATIONS = 50;
    static final long TYPING_MIN_INTERVAL_MS = 2_000;
    static final long BUZZ_MIN_INTERVAL_MS = 10_000;
    static final CloseStatus UNAUTHORIZED = new CloseStatus(4401, "ticket invalido");
    static final CloseStatus IDLE = new CloseStatus(4408, "inactividad");
    static final CloseStatus REPLACED = new CloseStatus(4409, "sustituida");
    static final CloseStatus TOO_MANY = new CloseStatus(4429, "demasiados errores");

    private Protocol() {}

    /** Un valor de enumeración tal como viaja por el cable: en minúsculas. */
    static String wire(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    /** Sobre de todo mensaje del cliente. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Envelope(Integer v, String type, UUID id, Map<String, Object> data) {}

    /** Sobre de todo mensaje del servidor. replyTo se omite si es null. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ServerEvent(int v, String type, UUID replyTo, Object data) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SendData(UUID conversationId, UUID clientId, String content) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SyncData(List<SyncItem> conversations) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SyncItem(UUID conversationId, Long afterSeq) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ReadData(UUID conversationId, Long upToSeq) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record PresenceData(String status) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TypingData(UUID conversationId) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record BuzzData(UUID conversationId) {}

    record PresenceItem(UUID userId, String status) {}

    record PresenceSnapshotData(String own, List<PresenceItem> presences) {}
}