package com.watchlog.api.web;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.LogService;
import com.watchlog.api.service.PublicAiOAuthService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/ai/timeline")
public class PublicAiTimelineController {
    private final PublicAiOAuthService tokenService;
    private final AuthService authService;
    private final LogService logService;

    public PublicAiTimelineController(PublicAiOAuthService tokenService, AuthService authService, LogService logService) {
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
            @RequestParam(value = "limit", defaultValue = "20") int limit,
            @RequestParam(value = "place", required = false) String place,
            @RequestParam(value = "occasion", required = false) String occasion
    ) {
        return AiTimeline.authorized(authorization, tokenService::verifyAccessToken, authService, grant ->
                AiTimeline.read(logService, grant, titleType, status, ott, sort, limit, place, occasion, true));
    }
}
