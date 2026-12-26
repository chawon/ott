package com.watchlog.api.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class StoryTicketAnalytics {
    static final String ENTRY_SOURCE = "story-ticket";
    private static final String EVENT_PREFIX = "story_ticket_";
    private static final Set<String> EVENTS = Set.of(
            "story_ticket_share_sheet_open", "story_ticket_issue", "story_ticket_share", "story_ticket_copy",
            "story_ticket_open", "story_ticket_watch_click", "story_ticket_draft_open"
    );
    private static final Map<String, Set<String>> ALLOWED_VALUES = Map.of(
            "locale", Set.of("ko", "en"),
            "viewerRole", Set.of("sender_self", "recipient"),
            "titleType", Set.of("movie", "series", "book"),
            "actionType", Set.of("direct_detail", "platform_search", "info_fallback"),
            "status", Set.of("DONE", "IN_PROGRESS", "WISHLIST"),
            "entryPoint", Set.of("story_ticket")
    );
    private static final Pattern URL_ORIGIN = Pattern.compile("(?i)^(?:https?:)?//[^/]+");
    private static final Pattern TICKET_PATH = Pattern.compile("^/(?:(ko|en)/)?t/[^/]+/?$");
    private static final Pattern SESSION_ID = Pattern.compile(
            "(?i)(?:no-session-)?[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private StoryTicketAnalytics() {}

    static boolean applies(String name, Map<String, Object> properties) {
        if (name.startsWith(EVENT_PREFIX)) {
            if (!EVENTS.contains(name)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown story ticket event");
            }
            return true;
        }
        return "story_ticket".equals(properties.get("entryPoint")) || ENTRY_SOURCE.equals(properties.get("entrySource"))
                || properties.containsKey("ticketCode") || properties.containsKey("ticketUrl")
                || maskedPath(properties.get("landingPath")) != null
                || maskedPath(properties.get("pagePath")) != null || isTicketReferrer(properties.get("referrer"));
    }

    static Map<String, Object> redactedProperties(Map<String, Object> properties) {
        var safe = new LinkedHashMap<String, Object>();
        ALLOWED_VALUES.forEach((key, values) -> {
            if (properties.get(key) instanceof String value && values.contains(value)) safe.put(key, value);
        });
        for (String key : Set.of("landingPath", "pagePath")) {
            String path = maskedPath(properties.get(key));
            if (path != null) safe.put(key, path);
        }
        if (ENTRY_SOURCE.equals(properties.get("entrySource"))) safe.put("entrySource", ENTRY_SOURCE);
        if (properties.get("isFirstLog") instanceof Boolean first) safe.put("isFirstLog", first);
        if (Boolean.TRUE.equals(properties.get("test"))) safe.put("test", true);
        return safe;
    }

    static String sessionId(String value) {
        return value != null && SESSION_ID.matcher(value).matches() ? value : null;
    }

    private static boolean isTicketReferrer(Object value) {
        if (!(value instanceof String text) || maskedPath(text) == null) return false;
        String referrer = text.strip();
        if (referrer.startsWith("/") && !referrer.startsWith("//")) return true;
        try {
            var uri = URI.create(referrer.startsWith("//") ? "https:" + referrer : referrer);
            return uri.getHost() != null && AcquisitionAnalyticsQuery.isSelfHost(uri.getHost().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException invalidUri) {
            return false;
        }
    }

    static String maskedPath(Object value) {
        if (!(value instanceof String text)) return null;
        String path = URL_ORIGIN.matcher(text.strip()).replaceFirst("").split("[?#]", 2)[0];
        var matcher = TICKET_PATH.matcher(path);
        if (!matcher.matches()) {
            if (path.indexOf('%') < 0) return null;
            try {
                matcher = TICKET_PATH.matcher(URLDecoder.decode(path, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException badEncoding) {
                return null;
            }
            if (!matcher.matches()) return null;
        }
        return "en".equals(matcher.group(1)) ? "/en/t/[ticket]" : "/t/[ticket]";
    }
}
