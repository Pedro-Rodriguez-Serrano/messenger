package dev.pedro.messenger.conversations.internal;

import dev.pedro.messenger.conversations.internal.ConversationService.Created;
import dev.pedro.messenger.conversations.ReadResult;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationsController {

    private final ConversationService service;

    public ConversationsController(ConversationService service) {
        this.service = service;
    }

    /** GET /api/v1/conversations: mis conversaciones. */
    @GetMapping
    public List<ConversationResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.listMine(me(jwt));
    }

    /** POST /api/v1/conversations: 201 si se crea, 200 si ya existía. */
    @PostMapping
    public ResponseEntity<ConversationResponse> open(@AuthenticationPrincipal Jwt jwt,
                                                     @Valid @RequestBody OpenConversationRequest body) {
        return respond(service.openDirect(me(jwt), body.userId()));
    }

    /** GET /api/v1/conversations/{id}/messages?before=&limit= */
    @GetMapping("/{conversationId}/messages")
    public MessagePageResponse messages(@AuthenticationPrincipal Jwt jwt,
                                        @PathVariable UUID conversationId,
                                        @RequestParam(required = false) Long before,
                                        @RequestParam(defaultValue = "50") int limit) {
        return service.listMessages(me(jwt), conversationId, before, limit);
    }

    /** POST /api/v1/conversations/{id}/messages: 201 si se guarda, 200 si era un reintento. */
    @PostMapping("/{conversationId}/messages")
    public ResponseEntity<MessageResponse> send(@AuthenticationPrincipal Jwt jwt,
                                                @PathVariable UUID conversationId,
                                                @Valid @RequestBody SendMessageRequest body) {
        return respond(service.send(me(jwt), conversationId, body.clientId(), body.content()));
    }

    private static <T> ResponseEntity<T> respond(Created<T> result) {
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(result.value());
    }

    private static UUID me(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    /** POST /api/v1/conversations/{id}/read: marca como leída hasta upToSeq. 200, 400, 403 o 404. */
    @PostMapping("/{conversationId}/read")
    public ReadStateResponse markRead(@AuthenticationPrincipal Jwt jwt,
                                      @PathVariable UUID conversationId,
                                      @Valid @RequestBody MarkReadRequest body) {
        ReadResult result = service.markRead(me(jwt), conversationId, body.upToSeq());
        return new ReadStateResponse(result.conversationId(), result.lastReadSeq());
    }

}