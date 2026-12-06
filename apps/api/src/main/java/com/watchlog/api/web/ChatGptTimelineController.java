package com.watchlog.api.web;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.LogService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/chatgpt/timeline")
public class ChatGptTimelineController {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final CacheControl PRIVATE_NO_STORE = CacheControl.noStore().cachePrivate();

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
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return invalidToken();
        }
        ChatGptTokenService.AccessGrant grant;
        try {
            grant = tokenService.verifyAccessToken(authorization.substring(BEARER_PREFIX.length()).trim());
        } catch (IllegalArgumentException invalidToken) {
            return invalidToken();
        }
        if (!authService.isActiveChatGptDevice(grant.userId(), grant.deviceId())) {
            return invalidToken();
        }
        if (!grant.canReadTimeline()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(PRIVATE_NO_STORE)
                    .header(HttpHeaders.WWW_AUTHENTICATE,
                            "Bearer error=\"insufficient_scope\", scope=\"" + ChatGptTokenService.TIMELINE_READ_SCOPE + "\"")
                    .body(Map.of("error", "insufficient_scope"));
        }
        return ResponseEntity.ok()
                .cacheControl(PRIVATE_NO_STORE)
                .body(logService.listForChatGpt(grant.userId(), titleType, status, ott, "history".equals(sort), limit));
    }

    private static ResponseEntity<Map<String, String>> invalidToken() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .cacheControl(PRIVATE_NO_STORE)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .body(Map.of("error", "invalid_token"));
    }
}
