package com.watchlog.api.web;

import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.ChatGptTimelineLogDto;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.LogService;
import com.watchlog.api.service.PublicAiOAuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai/timeline")
public class PublicAiTimelineController {
    private static final String BEARER_PREFIX = "Bearer ";
    private static final CacheControl PRIVATE_NO_STORE = CacheControl.noStore().cachePrivate();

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
        boolean hasPlaceFilter = place != null && !place.isBlank();
        boolean hasOccasionFilter = occasion != null && !occasion.isBlank();
        if ((hasPlaceFilter || hasOccasionFilter) && !grant.canReadContext()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(PRIVATE_NO_STORE)
                    .body(Map.of("error", "context_consent_required"));
        }
        Place placeFilter;
        Occasion occasionFilter;
        try {
            placeFilter = hasPlaceFilter ? Place.valueOf(place) : null;
            occasionFilter = hasOccasionFilter ? Occasion.valueOf(occasion) : null;
        } catch (IllegalArgumentException invalidContextFilter) {
            return ResponseEntity.badRequest().cacheControl(PRIVATE_NO_STORE)
                    .body(Map.of("error", "invalid_request"));
        }
        var items = logService.listForPublicAi(grant.userId(), titleType, status, ott, "history".equals(sort), limit,
                grant.canReadContext(), placeFilter, occasionFilter);
        boolean hasFilter = titleType != null || status != null || (ott != null && !ott.isBlank())
                || hasPlaceFilter || hasOccasionFilter;
        String emptyReason = null;
        if (items.isEmpty()) emptyReason = hasFilter ? "no_matches" : "empty_timeline";
        return ResponseEntity.ok().cacheControl(PRIVATE_NO_STORE).body(new Timeline(items, emptyReason));
    }

    private static ResponseEntity<Map<String, String>> invalidToken() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .cacheControl(PRIVATE_NO_STORE)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .body(Map.of("error", "invalid_token"));
    }

    public record Timeline(List<ChatGptTimelineLogDto> items, String emptyReason) {}
}
