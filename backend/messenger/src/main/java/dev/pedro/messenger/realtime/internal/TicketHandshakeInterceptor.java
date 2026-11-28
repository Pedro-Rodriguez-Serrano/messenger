package dev.pedro.messenger.realtime.internal;

import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;
import java.util.Map;

/**
 * Lee ?ticket= y, si vale, deja el userId en los atributos de la sesión.
 * Siempre acepta el handshake: si el ticket no vale, RealtimeHandler cierra con 4401,
 * para que el cliente pueda distinguirlo de un fallo de red.
 */
@Component
class TicketHandshakeInterceptor implements HandshakeInterceptor {

    static final String USER_ID = "userId";

    private final TicketService tickets;

    TicketHandshakeInterceptor(TicketService tickets) {
        this.tickets = tickets;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String ticket = UriComponentsBuilder.fromUri(request.getURI()).build()
                .getQueryParams().getFirst("ticket");
        tickets.consume(ticket).ifPresent(userId -> attributes.put(USER_ID, userId));
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // Nada que hacer
    }
}