package dev.pedro.messenger.realtime.internal;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/realtime")
public class TicketController {

    private final TicketService tickets;

    TicketController(TicketService tickets) {
        this.tickets = tickets;
    }

    /** POST /api/v1/realtime/tickets: 201 con un ticket de un solo uso. Requiere token. */
    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    public TicketResponse create(@AuthenticationPrincipal Jwt jwt) {
        String ticket = tickets.issue(UUID.fromString(jwt.getSubject()));
        return new TicketResponse(ticket, TicketService.TTL_SECONDS);
    }
}