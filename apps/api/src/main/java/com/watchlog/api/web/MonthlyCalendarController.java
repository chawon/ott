package com.watchlog.api.web;

import com.watchlog.api.service.MonthlyCalendarService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/logs/calendar")
public class MonthlyCalendarController {
    private static final CacheControl PRIVATE_NO_STORE = CacheControl.noStore().cachePrivate();
    private final MonthlyCalendarService calendar;

    public MonthlyCalendarController(MonthlyCalendarService calendar) {
        this.calendar = calendar;
    }

    @GetMapping("/month")
    public ResponseEntity<MonthlyCalendarService.MonthPage> month(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @RequestParam(value = "month", required = false) String month,
            @RequestParam(value = "timeZone", required = false) String timeZone,
            @RequestParam(value = "contentType", defaultValue = "all") String contentType,
            @RequestParam(value = "includeWishlist", defaultValue = "false") String includeWishlist,
            @RequestParam(value = "limit", defaultValue = "50") String limit,
            @RequestParam(value = "cursor", required = false) String cursor
    ) {
        var page = calendar.month(sessionIdentifier(userId), sessionIdentifier(deviceId),
                month, timeZone, contentType, includeWishlist, limit, cursor);
        return ResponseEntity.ok().cacheControl(PRIVATE_NO_STORE).body(page);
    }

    @GetMapping("/recall")
    public ResponseEntity<MonthlyCalendarService.RecallEvaluation> recall(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
            @RequestParam(value = "timeZone", required = false) String timeZone
    ) {
        var evaluation = calendar.recall(sessionIdentifier(userId), sessionIdentifier(deviceId), timeZone);
        return ResponseEntity.ok().cacheControl(PRIVATE_NO_STORE).body(evaluation);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> requestError(ResponseStatusException error) {
        var status = error.getStatusCode();
        if (status.equals(HttpStatus.UNAUTHORIZED)) {
            return ResponseEntity.status(status).cacheControl(PRIVATE_NO_STORE).body(Map.of("error", "invalid_device"));
        }
        if (!status.equals(HttpStatus.BAD_REQUEST) && !status.equals(HttpStatus.CONFLICT)) throw error;
        return ResponseEntity.status(status).cacheControl(PRIVATE_NO_STORE).body(Map.of("error", error.getReason()));
    }

    private static UUID sessionIdentifier(String value) {
        if (value == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }
}
