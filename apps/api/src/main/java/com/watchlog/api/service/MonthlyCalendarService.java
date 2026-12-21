package com.watchlog.api.service;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.WatchLogDto;
import com.watchlog.api.repo.WatchLogRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class MonthlyCalendarService {
    private static final Set<String> TIME_ZONES = Set.copyOf(ZoneId.getAvailableZoneIds());
    private static final UUID FIRST_PAGE_ID = new UUID(0, 0);
    private static final List<Status> DEFAULT_STATES = List.of(Status.DONE, Status.IN_PROGRESS);
    private static final List<Status> STATES_WITH_WISHLIST = List.of(Status.DONE, Status.IN_PROGRESS, Status.WISHLIST);
    static final String RECALL_POLICY = "v1";

    private final AuthService auth;
    private final WatchLogRepository logs;
    private final JdbcClient jdbc;

    public MonthlyCalendarService(AuthService auth, WatchLogRepository logs, JdbcClient jdbc) {
        this.auth = auth;
        this.logs = logs;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MonthPage month(UUID userId, UUID deviceId, String month, String timeZone,
                           String contentType, String includeWishlist, String limit, String cursor) {
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        auth.requireActiveDevice(userId, deviceId);
        ZoneId zone = parseTimeZone(timeZone);
        YearMonth selected = parseMonth(month);
        List<TitleType> types = switch (contentType) {
            case "all" -> List.of(TitleType.values());
            case "video" -> List.of(TitleType.movie, TitleType.series);
            case "book" -> List.of(TitleType.book);
            default -> throw invalidRequest();
        };
        List<Status> states = switch (includeWishlist) {
            case "false" -> DEFAULT_STATES;
            case "true" -> STATES_WITH_WISHLIST;
            default -> throw invalidRequest();
        };
        int pageSize = parseLimit(limit);
        OffsetDateTime from = dayStart(selected.atDay(1), zone);
        OffsetDateTime to = dayStart(selected.plusMonths(1).atDay(1), zone);
        String scope = scope(userId, selected, zone, contentType, includeWishlist);
        CalendarCursor pageCursor = cursor == null ? null : CalendarCursor.decode(cursor);
        if (pageCursor != null && !scope.equals(pageCursor.scope())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "cursor_scope_mismatch");
        }
        if (pageCursor != null && (pageCursor.asOf().isAfter(startedAt)
                || pageCursor.position().at().isBefore(from) || !pageCursor.position().at().isBefore(to))) {
            throw invalidCursor();
        }

        // The revision and all joined log rows must come from the same MVCC snapshot.
        Revisions revision = revisions(userId);
        if (pageCursor != null && !revision.equals(pageCursor.revision())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "cursor_stale");
        }
        var position = pageCursor == null ? new WatchLogCursor.Decoded(to, FIRST_PAGE_ID) : pageCursor.position();
        var found = logs.findCalendarPage(userId, from, to, states, types, position.at(), position.id(),
                PageRequest.of(0, pageSize + 1));
        boolean complete = found.size() <= pageSize;
        var items = found.stream().limit(pageSize).map(WatchLogDto::from).toList();
        Instant asOf = pageCursor == null ? startedAt : pageCursor.asOf();
        String next = complete ? null : new CalendarCursor(scope, revision, asOf,
                new WatchLogCursor.Decoded(found.get(pageSize - 1).getWatchedAt(), found.get(pageSize - 1).getId())).encode();
        return new MonthPage(items, from, to, asOf, next, complete);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public RecallEvaluation recall(UUID userId, UUID deviceId, String timeZone) {
        Instant evaluatedAt = Instant.now();
        auth.requireActiveDevice(userId, deviceId);
        ZoneId zone = parseTimeZone(timeZone);
        LocalDate today = evaluatedAt.atZone(zone).toLocalDate();
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<RecallWindow> windows = List.of(
                new RecallWindow("year", today.minusYears(1), 3),
                new RecallWindow("six_months", today.minusMonths(6), 3),
                new RecallWindow("month", today.minusMonths(1), 2)
        );
        for (var window : windows) {
            OffsetDateTime from = dayStart(window.anchor().minusDays(window.radius()), zone);
            OffsetDateTime to = dayStart(window.anchor().plusDays(window.radius() + 1L), zone);
            var rows = logs.findRecallCandidates(userId, from, to, PageRequest.of(0, 1));
            if (!rows.isEmpty()) {
                return new RecallEvaluation("eligible", UUID.randomUUID(), RECALL_POLICY, evaluatedAt, today, weekStart,
                        new RecallCandidate(window.name(), WatchLogDto.from(rows.getFirst())));
            }
        }
        return new RecallEvaluation("ineligible", UUID.randomUUID(), RECALL_POLICY, evaluatedAt, today, weekStart, null);
    }

    private Revisions revisions(UUID userId) {
        return jdbc.sql("""
                        select coalesce((select revision from calendar_log_revisions where user_id = :user), 0) as logs,
                               revision as titles
                        from calendar_title_revision where id = 1
                        """).param("user", userId)
                .query((row, number) -> new Revisions(row.getLong("logs"), row.getLong("titles"))).single();
    }

    private static ZoneId parseTimeZone(String value) {
        if (value == null || !TIME_ZONES.contains(value)) throw invalidRequest();
        return ZoneId.of(value);
    }

    private static YearMonth parseMonth(String value) {
        if (value == null || !value.matches("[0-9]{4}-[0-9]{2}")) throw invalidRequest();
        try {
            YearMonth result = YearMonth.parse(value);
            if (result.getYear() == 0) throw invalidRequest();
            return result;
        } catch (DateTimeException invalid) {
            throw invalidRequest();
        }
    }

    private static int parseLimit(String limit) {
        try {
            int value = Integer.parseInt(limit);
            if (value >= 1 && value <= 100) return value;
        } catch (NumberFormatException invalid) {
            throw invalidRequest();
        }
        throw invalidRequest();
    }

    private static OffsetDateTime dayStart(LocalDate day, ZoneId zone) {
        return day.atStartOfDay(zone).withZoneSameInstant(ZoneOffset.UTC).toOffsetDateTime();
    }

    private static String scope(UUID userId, YearMonth month, ZoneId zone, String media, String wishlist) {
        String value = String.join("\n", userId.toString(), month.toString(), zone.getId(), media, wishlist);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }

    private static ResponseStatusException invalidRequest() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid_calendar_request");
    }

    private static ResponseStatusException invalidCursor() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid_cursor");
    }

    private record Revisions(long logs, long titles) {}

    private record CalendarCursor(String scope, Revisions revision, Instant asOf, WatchLogCursor.Decoded position) {
        String encode() {
            return String.join(".", "1", scope, Long.toString(revision.logs()), Long.toString(revision.titles()),
                    Long.toString(asOf.toEpochMilli()), WatchLogCursor.encode(false, position.at(), position.id()));
        }

        static CalendarCursor decode(String cursor) {
            if (cursor.length() > 512) throw invalidCursor();
            String[] parts = cursor.split("\\.", -1);
            if (parts.length != 6 || !parts[0].equals("1") || !parts[1].matches("[0-9a-f]{64}") || parts[5].isBlank()) {
                throw invalidCursor();
            }
            try {
                long logs = Long.parseLong(parts[2]);
                long titles = Long.parseLong(parts[3]);
                if (logs < 0 || titles < 0) throw invalidCursor();
                return new CalendarCursor(parts[1], new Revisions(logs, titles), Instant.ofEpochMilli(Long.parseLong(parts[4])),
                        WatchLogCursor.decode(parts[5], false));
            } catch (IllegalArgumentException invalid) {
                throw invalidCursor();
            }
        }
    }

    private record RecallWindow(String name, LocalDate anchor, int radius) {}

    public record MonthPage(List<WatchLogDto> items, OffsetDateTime from, OffsetDateTime to, Instant asOf,
                            String nextCursor, boolean complete) {}

    public record RecallCandidate(String window, WatchLogDto record) {}

    public record RecallEvaluation(String eligibility, UUID evaluationId, String policyVersion, Instant evaluatedAt,
                                   LocalDate localDate, LocalDate weekStart, RecallCandidate candidate) {}
}
