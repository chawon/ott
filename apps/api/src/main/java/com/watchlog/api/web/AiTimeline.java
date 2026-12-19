package com.watchlog.api.web;

import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.ChatGptTimelineLogDto;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.LogService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class AiTimeline {
    private static final String BEARER_PREFIX = "Bearer ";
    static final CacheControl PRIVATE_NO_STORE = CacheControl.noStore().cachePrivate();

    private AiTimeline() {}

    static ResponseEntity<?> authorized(String authorization, Function<String, ChatGptTokenService.AccessGrant> verifier,
                                        AuthService auth, Function<ChatGptTokenService.AccessGrant, ResponseEntity<?>> read) {
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return invalidToken();
        }
        ChatGptTokenService.AccessGrant grant;
        try {
            grant = verifier.apply(authorization.substring(BEARER_PREFIX.length()).trim());
        } catch (IllegalArgumentException invalid) {
            return invalidToken();
        }
        if (!auth.isActiveChatGptDevice(grant.userId(), grant.deviceId())) return invalidToken();
        if (!grant.canReadTimeline()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(PRIVATE_NO_STORE)
                    .header(HttpHeaders.WWW_AUTHENTICATE,
                            "Bearer error=\"insufficient_scope\", scope=\"" + ChatGptTokenService.TIMELINE_READ_SCOPE + "\"")
                    .body(Map.of("error", "insufficient_scope"));
        }
        return read.apply(grant);
    }

    static ResponseEntity<?> read(LogService logs, ChatGptTokenService.AccessGrant grant, TitleType titleType,
                                  Status status, String ott, String sort, int limit, String place, String occasion,
                                  boolean includeSeriesPosition) {
        boolean hasPlace = place != null && !place.isBlank();
        boolean hasOccasion = occasion != null && !occasion.isBlank();
        if ((hasPlace || hasOccasion) && !grant.canReadContext()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).cacheControl(PRIVATE_NO_STORE)
                    .body(Map.of("error", "context_consent_required"));
        }
        Place placeFilter;
        Occasion occasionFilter;
        try {
            placeFilter = hasPlace ? Place.valueOf(place) : null;
            occasionFilter = hasOccasion ? Occasion.valueOf(occasion) : null;
        } catch (IllegalArgumentException invalidFilter) {
            return ResponseEntity.badRequest().cacheControl(PRIVATE_NO_STORE)
                    .body(Map.of("error", "invalid_request"));
        }

        var items = logs.listForAiTimeline(grant.userId(), titleType, status, ott, "history".equals(sort), limit,
                grant.canReadContext(), placeFilter, occasionFilter, includeSeriesPosition);
        boolean filtered = titleType != null || status != null || (ott != null && !ott.isBlank()) || hasPlace || hasOccasion;
        String emptyReason = items.isEmpty() ? (filtered ? "no_matches" : "empty_timeline") : null;
        return ResponseEntity.ok().cacheControl(PRIVATE_NO_STORE).body(new Result(items, emptyReason));
    }

    private static ResponseEntity<Map<String, String>> invalidToken() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).cacheControl(PRIVATE_NO_STORE)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .body(Map.of("error", "invalid_token"));
    }

    private record Result(List<ChatGptTimelineLogDto> items, String emptyReason) {}
}
