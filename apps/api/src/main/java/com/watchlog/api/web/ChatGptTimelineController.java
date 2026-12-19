package com.watchlog.api.web;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.LogService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chatgpt/timeline")
public class ChatGptTimelineController {
    private final ChatGptTokenService tokenService;
    private final AuthService authService;
    private final LogService logService;

    public ChatGptTimelineController(ChatGptTokenService tokenService, AuthService authService, LogService logService) {
        this.tokenService = tokenService;
        this.authService = authService;
        this.logService = logService;
    }

    @GetMapping("/logs")
    public ResponseEntity<?> listRecentLogs(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(value = "titleType", required = false) TitleType titleType,
            @RequestParam(value = "status", required = false) Status status,
            @RequestParam(value = "ott", required = false) String ott,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "limit", defaultValue = "20") int limit
    ) {
        return AiTimeline.authorized(authorization, tokenService::verifyAccessToken, authService, grant ->
                ResponseEntity.ok().cacheControl(AiTimeline.PRIVATE_NO_STORE)
                        .body(logService.listForChatGpt(grant.userId(), titleType, status, ott, "history".equals(sort), limit)));
    }

    @GetMapping("/v2/logs")
    public ResponseEntity<?> listRecentLogsV2(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestParam(value = "titleType", required = false) TitleType titleType,
            @RequestParam(value = "status", required = false) Status status,
            @RequestParam(value = "ott", required = false) String ott,
            @RequestParam(value = "sort", required = false) String sort,
            @RequestParam(value = "limit", defaultValue = "20") int limit,
            @RequestParam(value = "place", required = false) String place,
            @RequestParam(value = "occasion", required = false) String occasion
    ) {
        return AiTimeline.authorized(authorization, tokenService::verifyAccessToken, authService, grant ->
                AiTimeline.read(logService, grant, titleType, status, ott, sort, limit, place, occasion, false));
    }
}
