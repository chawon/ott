package com.watchlog.api.web;

import com.watchlog.api.dto.IssueStoryTicketRequest;
import com.watchlog.api.service.StoryTicketService;
import jakarta.validation.Valid;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/story-tickets")
public class StoryTicketController {
    private final StoryTicketService tickets;

    public StoryTicketController(StoryTicketService tickets) {
        this.tickets = tickets;
    }

    @PostMapping
    public ResponseEntity<StoryTicketService.IssuedTicket> issue(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId,
            @RequestHeader(value = "Idempotency-Key", required = false) String requestKey,
            @Valid @RequestBody IssueStoryTicketRequest request
    ) {
        var result = tickets.issue(userId, deviceId, requestKey, request);
        return response(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.issued());
    }

    @GetMapping("/{code}")
    public ResponseEntity<?> read(@PathVariable String code, @RequestParam(defaultValue = "full") String view) {
        if (!"full".equals(view) && !"preview".equals(view)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid_request");
        }
        var ticket = tickets.read(code);
        return response(HttpStatus.OK).body("preview".equals(view) ? tickets.preview(ticket) : ticket);
    }

    @GetMapping
    public ResponseEntity<StoryTicketService.OwnedPage> listOpen(
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId,
            @RequestParam(required = false) UUID logId,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") int limit
    ) {
        return response(HttpStatus.OK).body(tickets.listOpen(userId, deviceId, logId, cursor, limit));
    }

    @DeleteMapping("/{code}")
    public ResponseEntity<Void> close(
            @PathVariable String code,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId
    ) {
        tickets.close(userId, deviceId, code);
        return response(HttpStatus.NO_CONTENT).build();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorBody> requestFailed(ResponseStatusException exception) {
        HttpStatusCode status = exception.getStatusCode();
        var builder = response(status);
        if (status.value() == 429) builder.header("Retry-After", "60");
        String code = status.value() == 401 ? "active_device_required" : exception.getReason();
        return builder.body(new ErrorBody(code));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            ServletRequestBindingException.class, TypeMismatchException.class})
    public ResponseEntity<ErrorBody> invalidRequest() {
        return response(HttpStatus.BAD_REQUEST).body(new ErrorBody("invalid_request"));
    }

    private static ResponseEntity.BodyBuilder response(HttpStatusCode status) {
        return ResponseEntity.status(status)
                .cacheControl(CacheControl.noStore())
                .header("Referrer-Policy", "no-referrer")
                .header("X-Robots-Tag", "noindex, nofollow");
    }

    public record ErrorBody(String error) {}
}
