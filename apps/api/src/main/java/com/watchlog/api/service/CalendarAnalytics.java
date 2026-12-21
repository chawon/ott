package com.watchlog.api.service;

import com.watchlog.api.dto.TrackAnalyticsEventRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class CalendarAnalytics {
    private static final Set<String> CALENDAR_EVENTS = Set.of(
            "calendar_entry_impression", "calendar_open", "calendar_month_change", "calendar_day_select");
    private static final Set<String> RECALL_EVENTS = Set.of("recall_eligibility", "recall_impression", "recall_detail_open");
    private static final Set<String> PLATFORMS = Set.of("web", "pwa", "twa");
    private static final Set<String> ELIGIBILITY = Set.of("eligible", "ineligible", "unknown");
    private static final Set<String> SOURCES = Set.of("server", "local", "unknown");

    private CalendarAnalytics() {}

    static boolean applies(String name) {
        return name.startsWith("calendar_") || name.startsWith("recall_");
    }

    static Map<String, Object> properties(TrackAnalyticsEventRequest request, Map<String, Object> incoming) {
        if (request.eventId() == null || request.occurredAt() == null || !PLATFORMS.contains(request.platform())) {
            throw invalid();
        }
        var safe = new LinkedHashMap<String, Object>();
        if (Boolean.TRUE.equals(incoming.get("test"))) safe.put("test", true);
        String event = request.eventName();
        if (CALENDAR_EVENTS.contains(event)) return safe;
        if (!RECALL_EVENTS.contains(event) || !MonthlyCalendarService.RECALL_POLICY.equals(incoming.get("policyVersion"))) {
            throw invalid();
        }

        safe.put("evaluationId", evaluationId(incoming.get("evaluationId")));
        safe.put("policyVersion", MonthlyCalendarService.RECALL_POLICY);
        if (event.equals("recall_eligibility")) {
            if (!(incoming.get("eligibility") instanceof String eligibility) || !ELIGIBILITY.contains(eligibility)
                    || !(incoming.get("source") instanceof String source) || !SOURCES.contains(source)
                    || !(incoming.get("complete") instanceof Boolean complete)) throw invalid();
            if (complete == eligibility.equals("unknown") || (complete && source.equals("unknown"))) throw invalid();
            safe.put("eligibility", eligibility);
            safe.put("source", source);
            safe.put("complete", complete);
        }
        return safe;
    }

    private static String evaluationId(Object value) {
        if (value instanceof String text && text.length() == 36) {
            try {
                String canonical = UUID.fromString(text).toString();
                if (canonical.equals(text)) return canonical;
            } catch (IllegalArgumentException invalid) {
                throw invalid();
            }
        }
        throw invalid();
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid calendar analytics event");
    }
}
