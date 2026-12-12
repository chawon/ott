package com.watchlog.api.web;

import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.dto.CreateWatchLogRequest;
import com.watchlog.api.dto.UpdateWatchLogRequest;
import com.watchlog.api.dto.WatchLogDto;
import com.watchlog.api.dto.WatchLogPageDto;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.LogService;
import com.watchlog.api.service.WatchLogHistoryService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/logs")
public class LogController {

    private final LogService logService;
    private final WatchLogHistoryService historyService;
    private final AuthService authService;

    public LogController(LogService logService, WatchLogHistoryService historyService, AuthService authService) {
        this.logService = logService;
        this.historyService = historyService;
        this.authService = authService;
    }

    @GetMapping
    public List<WatchLogDto> list(
            @RequestParam(value = "titleId", required = false) UUID titleId,
            @RequestParam(value = "status", required = false) Status status,
            @RequestParam(value = "origin", required = false) com.watchlog.api.domain.LogOrigin origin,
            @RequestParam(value = "ott", required = false) String ott,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "place", required = false) Place place,
            @RequestParam(value = "occasion", required = false) Occasion occasion,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "limit", defaultValue = "50") int limit,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId
    ) {
        authService.requireActiveDevice(userId, deviceId);
        boolean sortByHistory = "history".equalsIgnoreCase(sort);
        return logService.list(titleId, status, origin, ott, query, place, occasion, limit, userId, sortByHistory)
                .stream()
                .map(WatchLogDto::from)
                .toList();
    }

    @GetMapping("/page")
    public WatchLogPageDto listPage(
            @RequestParam(value = "titleId", required = false) UUID titleId,
            @RequestParam(value = "status", required = false) Status status,
            @RequestParam(value = "origin", required = false) com.watchlog.api.domain.LogOrigin origin,
            @RequestParam(value = "ott", required = false) String ott,
            @RequestParam(value = "q", required = false) String query,
            @RequestParam(value = "place", required = false) Place place,
            @RequestParam(value = "occasion", required = false) Occasion occasion,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "contentType", required = false) String contentType,
            @RequestParam(value = "cursor", required = false) String cursor,
            @RequestParam(value = "limit", defaultValue = "50") int limit,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId
    ) {
        authService.requireActiveDevice(userId, deviceId);
        boolean sortByHistory = "history".equalsIgnoreCase(sort);
        var page = logService.listPage(
                titleId, status, origin, ott, query, place, occasion, limit, userId,
                sortByHistory, contentType, cursor
        );
        return new WatchLogPageDto(
                page.items().stream().map(WatchLogDto::from).toList(),
                page.nextCursor()
        );
    }

    @PostMapping
    public WatchLogDto create(
            @Valid @RequestBody CreateWatchLogRequest req,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language
    ) {
        authService.requireActiveDevice(userId, deviceId);
        return WatchLogDto.from(logService.create(req, userId, language));
    }

    @PatchMapping("/{id}")
    public WatchLogDto update(
            @PathVariable UUID id,
            @RequestBody UpdateWatchLogRequest req,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId
    ) {
        authService.requireActiveDevice(userId, deviceId);
        return WatchLogDto.from(logService.update(id, req, userId));
    }

    @GetMapping("/{id}/history")
    public List<com.watchlog.api.dto.WatchLogHistoryDto> history(
            @PathVariable UUID id,
            @RequestParam(value = "limit", defaultValue = "50") int limit,
            @RequestHeader(value = "X-User-Id", required = false) UUID userId,
            @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId
    ) {
        authService.requireActiveDevice(userId, deviceId);
        return historyService.list(id, userId, limit).stream()
                .map(com.watchlog.api.dto.WatchLogHistoryDto::from)
                .toList();
    }

}
