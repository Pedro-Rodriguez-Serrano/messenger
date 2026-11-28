package dev.pedro.messenger.realtime.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.TextMessage;
import tools.jackson.databind.ObjectMapper;
import java.util.UUID;

/** Único sitio que escribe en una conexión: monta el sobre y lo envía. */
@Component
class EventSender {

    private static final Logger log = LoggerFactory.getLogger(EventSender.class);

    private final ObjectMapper mapper;

    EventSender(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    void send(Connection connection, String type, UUID replyTo, Object data) {
        try {
            String json = mapper.writeValueAsString(
                    new Protocol.ServerEvent(Protocol.VERSION, type, replyTo, data));
            connection.session().sendMessage(new TextMessage(json));
        } catch (Exception e) {
            log.warn("No se pudo enviar '{}' a la conexión {}: {}", type, connection.id(), e.toString());
        }
    }
}