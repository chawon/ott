package com.watchlog.api.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.dto.AdminActivitySummaryDto;
import com.watchlog.api.dto.AdminAcquisitionAnalyticsDto;
import com.watchlog.api.dto.AdminAcquisitionDailyDto;
import com.watchlog.api.dto.AdminAcquisitionDimensionDto;
import com.watchlog.api.dto.AdminAcquisitionSummaryDto;
import com.watchlog.api.dto.AdminAnalyticsOverviewDto;
import com.watchlog.api.dto.AdminCalendarAnalyticsDto;
import com.watchlog.api.dto.AdminCuratedAnalyticsDto;
import com.watchlog.api.dto.AdminDailyAnalyticsDto;
import com.watchlog.api.dto.AdminDimensionSummaryDto;
import com.watchlog.api.dto.AdminEventBreakdownDto;
import com.watchlog.api.dto.AdminEventRowDto;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto;
import com.watchlog.api.dto.AdminPlatformSummaryDto;
import com.watchlog.api.dto.AdminMigrationStatusDto;
import com.watchlog.api.dto.AdminRetentionDto;
import com.watchlog.api.dto.PersonalAnalyticsReportDto;
import com.watchlog.api.dto.SeasonalRecapDto;
import com.watchlog.api.dto.SeasonalRecapPosterDto;
import com.watchlog.api.dto.TrackAnalyticsEventRequest;
import com.watchlog.api.dto.TrackAnalyticsEventResponse;
import com.watchlog.api.repo.WatchLogRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Stream;

@Service
public class AnalyticsService {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalDate H1_RECAP_VISIBLE_FROM = LocalDate.of(2026, 7, 1);
    private static final LocalDate H1_RECAP_VISIBLE_UNTIL = LocalDate.of(2026, 8, 1);
    private static final String YEAR_END_RECAP_KEY = "2026-YEAR";
    private static final String DEFAULT_YEAR_END_RECAP_VISIBLE_FROM = "2026-12-01T00:00:00+09:00";
    private static final OffsetDateTime YEAR_END_RECAP_EARLIEST_START =
            OffsetDateTime.parse(DEFAULT_YEAR_END_RECAP_VISIBLE_FROM);
    private static final OffsetDateTime YEAR_END_RECAP_VISIBLE_UNTIL =
            LocalDate.of(2027, 1, 11).atStartOfDay(KST).toOffsetDateTime();
    private static final LocalDate YEAR_END_RECAP_RECORDS_UNTIL = LocalDate.of(2027, 1, 1);
    private static final Comparator<WatchLogEntity> YEAR_END_POSTER_ORDER = Comparator
            .comparing((WatchLogEntity log) -> log.getStatus() != Status.DONE)
            .thenComparing(Comparator.comparingDouble(AnalyticsService::positiveRating).reversed())
            .thenComparing(Comparator.comparingLong(AnalyticsService::watchedAtMillis).reversed())
            .thenComparing(log -> log.getTitle() == null ? "" : log.getTitle().getId().toString())
            .thenComparing(log -> log.getId().toString());

    private final JdbcTemplate jdbcTemplate;
    private final AnalyticsMetricsQuery analyticsMetricsQuery;
    private final AcquisitionAnalyticsQuery acquisitionAnalyticsQuery;
    private final CuratedAnalyticsQuery curatedAnalyticsQuery;
    private final WatchLogRepository watchLogRepository;
    private final AnalyticsObservation observation;
    private final String adminAnalyticsToken;
    private final OffsetDateTime yearEndRecapVisibleFrom;
    private final Clock reportClock;
    private final AdminLaunchAnalyticsQuery launchAnalytics;
    private final AdminRetentionAnalyticsQuery retentionAnalytics;

    @org.springframework.beans.factory.annotation.Autowired
    public AnalyticsService(
            JdbcTemplate jdbcTemplate,
            AnalyticsMetricsQuery analyticsMetricsQuery,
            AcquisitionAnalyticsQuery acquisitionAnalyticsQuery,
            CuratedAnalyticsQuery curatedAnalyticsQuery,
            WatchLogRepository watchLogRepository,
            AnalyticsObservation observation,
            @Value("${admin.analytics.token:}") String adminAnalyticsToken,
            @Value("${YEAR_END_RECAP_VISIBLE_FROM:" + DEFAULT_YEAR_END_RECAP_VISIBLE_FROM + "}")
            String yearEndRecapVisibleFrom
    ) {
        this(
                jdbcTemplate,
                analyticsMetricsQuery,
                acquisitionAnalyticsQuery,
                curatedAnalyticsQuery,
                watchLogRepository,
                observation,
                adminAnalyticsToken,
                OffsetDateTime.parse(yearEndRecapVisibleFrom),
                Clock.systemUTC()
        );
    }

    AnalyticsService(
            JdbcTemplate jdbcTemplate,
            AnalyticsMetricsQuery analyticsMetricsQuery,
            AcquisitionAnalyticsQuery acquisitionAnalyticsQuery,
            CuratedAnalyticsQuery curatedAnalyticsQuery,
            WatchLogRepository watchLogRepository,
            AnalyticsObservation observation,
            String adminAnalyticsToken,
            OffsetDateTime yearEndRecapVisibleFrom,
            Clock reportClock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.analyticsMetricsQuery = analyticsMetricsQuery;
        this.acquisitionAnalyticsQuery = acquisitionAnalyticsQuery;
        this.curatedAnalyticsQuery = curatedAnalyticsQuery;
        this.watchLogRepository = watchLogRepository;
        this.observation = observation;
        this.adminAnalyticsToken = adminAnalyticsToken;
        this.yearEndRecapVisibleFrom = yearEndRecapVisibleFrom.isBefore(YEAR_END_RECAP_EARLIEST_START)
                ? YEAR_END_RECAP_EARLIEST_START
                : yearEndRecapVisibleFrom;
        this.reportClock = reportClock;
        this.launchAnalytics = new AdminLaunchAnalyticsQuery(jdbcTemplate, observation);
        this.retentionAnalytics = new AdminRetentionAnalyticsQuery(jdbcTemplate, observation);
    }

    public AnalyticsService(
            JdbcTemplate jdbcTemplate,
            AnalyticsMetricsQuery analyticsMetricsQuery,
            AcquisitionAnalyticsQuery acquisitionAnalyticsQuery,
            WatchLogRepository watchLogRepository,
            AnalyticsObservation observation,
            String adminAnalyticsToken
    ) {
        this(
                jdbcTemplate,
                analyticsMetricsQuery,
                acquisitionAnalyticsQuery,
                null,
                watchLogRepository,
                observation,
                adminAnalyticsToken,
                DEFAULT_YEAR_END_RECAP_VISIBLE_FROM
        );
    }

    @Transactional
    public TrackAnalyticsEventResponse trackEvent(TrackAnalyticsEventRequest req, UUID userId, UUID clientId,
                                                  String clientPlatform) {
        UUID eventId = req.eventId() == null ? UUID.randomUUID() : req.eventId();
        OffsetDateTime occurredAt = req.occurredAt() == null ? OffsetDateTime.now() : req.occurredAt();
        Map<String, Object> properties = req.properties() == null ? Map.of() : req.properties();
        boolean calendarEvent = CalendarAnalytics.applies(req.eventName());
        boolean ticketEvent = !calendarEvent && StoryTicketAnalytics.applies(req.eventName(), properties);
        if (calendarEvent) {
            properties = CalendarAnalytics.properties(req, properties, clientPlatform);
        } else if (CalendarAnalytics.isNativePlatform(req.platform()) && !"ios_native".equals(req.platform())) {
            throw new IllegalArgumentException("This platform is only supported for calendar and recall events");
        }
        UUID eventUserId = ticketEvent ? null : userId;
        String incomingSession = ticketEvent ? StoryTicketAnalytics.sessionId(req.sessionId()) : req.sessionId();
        String sessionId = (incomingSession == null || incomingSession.isBlank())
                ? "anon-" + eventId
                : incomingSession.trim();
        String clientVersion = (req.clientVersion() == null || req.clientVersion().isBlank())
                ? null
                : req.clientVersion().trim();
        if (ticketEvent && !"web".equals(clientVersion)) clientVersion = null;

        String propertiesJson;
        try {
            propertiesJson = OBJECT_MAPPER.writeValueAsString(
                    ticketEvent ? StoryTicketAnalytics.redactedProperties(properties) : properties);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid properties payload");
        }

        int inserted = jdbcTemplate.update("""
                insert into analytics_events (
                    event_id, user_id, client_id, session_id, event_name, platform, client_version, properties, occurred_at, created_at
                ) values (?, (select id from users where id = ? for key share), ?, ?, ?, ?, ?, cast(? as jsonb), ?, now())
                on conflict (event_id) do nothing
                """,
                eventId,
                eventUserId,
                ticketEvent ? null : clientId,
                sessionId,
                req.eventName(),
                req.platform(),
                clientVersion,
                propertiesJson,
                occurredAt
        );

        return new TrackAnalyticsEventResponse(eventId, inserted > 0, occurredAt);
    }

    @Transactional(readOnly = true)
    public PersonalAnalyticsReportDto personalReport(UUID userId) {
        return personalReport(userId, null);
    }

    @Transactional(readOnly = true)
    public PersonalAnalyticsReportDto personalReport(UUID userId, String requestedRecap) {
        if (userId == null) {
            throw new IllegalArgumentException("X-User-Id header is required");
        }

        List<WatchLogEntity> logs = watchLogRepository.findByUserId(userId).stream()
                .filter(l -> l.getDeletedAt() == null)
                .toList();
        if (logs.isEmpty()) {
            return new PersonalAnalyticsReportDto(0, 0, 0, 0, 0, "-", "-", "-", 0, 0, null, 0, List.of(), "-", 0, 0, null, null, null, null, null);
        }

        OffsetDateTime now = OffsetDateTime.now(reportClock.withZone(KST));
        int thisMonthLogs = 0;
        int doneCount = 0;
        int ratingCount = 0;
        int noteCount = 0;
        OffsetDateTime lastLoggedAt = logs.getFirst().getWatchedAt();
        Map<String, Integer> typeCounts = new HashMap<>();
        Map<String, Integer> placeCounts = new HashMap<>();
        Map<String, Integer> occasionCounts = new HashMap<>();
        Map<String, Integer> monthlyGenreCounts = new HashMap<>();
        Set<LocalDate> activeDays = new HashSet<>();
        LocalDate today = now.toLocalDate();
        LocalDate thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate previousMonday = thisMonday.minusWeeks(1);
        int previousWeekLogs = 0;
        Map<UUID, PosterAccumulator> previousWeekPosterCounts = new HashMap<>();

        for (WatchLogEntity log : logs) {
            OffsetDateTime watchedAt = log.getWatchedAt();
            LocalDate watchedDate = watchedAt.atZoneSameInstant(KST).toLocalDate();
            if (watchedDate.getYear() == today.getYear() && watchedDate.getMonthValue() == today.getMonthValue()) {
                thisMonthLogs += 1;
                if (log.getTitle() != null && log.getTitle().getGenres() != null) {
                    for (String genre : log.getTitle().getGenres()) {
                        if (genre != null && !genre.isBlank()) {
                            monthlyGenreCounts.merge(genre.trim(), 1, Integer::sum);
                        }
                    }
                }
            }
            if (!watchedDate.isBefore(previousMonday) && watchedDate.isBefore(thisMonday)) {
                previousWeekLogs += 1;
                accumulatePoster(previousWeekPosterCounts, log);
            }
            if (log.getStatus() != null && "DONE".equals(log.getStatus().name())) {
                doneCount += 1;
            }
            if (log.getRating() != null) {
                ratingCount += 1;
            }
            if (log.getNote() != null && !log.getNote().trim().isEmpty()) {
                noteCount += 1;
            }
            if (lastLoggedAt == null || watchedAt.isAfter(lastLoggedAt)) {
                lastLoggedAt = watchedAt;
            }
            if (log.getTitle() != null && log.getTitle().getType() != null) {
                typeCounts.merge(log.getTitle().getType().name(), 1, Integer::sum);
            }
            if (log.getPlace() != null) {
                placeCounts.merge(log.getPlace().name(), 1, Integer::sum);
            }
            if (log.getOccasion() != null) {
                occasionCounts.merge(log.getOccasion().name(), 1, Integer::sum);
            }
            activeDays.add(watchedDate);
        }

        WatchLogEntity continueSeriesLog = SeriesContinueCandidates.latestEligible(logs, today, KST).orElse(null);
        Streak streak = calculateStreak(activeDays, now.toLocalDate());
        LocalDate lastLoggedDate = lastLoggedAt == null ? null : lastLoggedAt.atZoneSameInstant(KST).toLocalDate();
        int daysSinceLastLog = lastLoggedDate == null ? 0 : Math.max(0, (int) ChronoUnit.DAYS.between(lastLoggedDate, today));
        TopCount monthlyTopGenre = topCount(monthlyGenreCounts);

        return new PersonalAnalyticsReportDto(
                logs.size(),
                thisMonthLogs,
                pct(doneCount, logs.size()),
                pct(ratingCount, logs.size()),
                pct(noteCount, logs.size()),
                topKey(typeCounts),
                topKey(placeCounts),
                topKey(occasionCounts),
                streak.currentDays(),
                streak.longestDays(),
                lastLoggedAt,
                previousWeekLogs,
                topPosters(previousWeekPosterCounts),
                monthlyTopGenre.label(),
                monthlyTopGenre.count(),
                daysSinceLastLog,
                continueSeriesLog == null ? null : continueSeriesLog.getTitle().getId(),
                continueSeriesLog == null ? null : continueSeriesLog.getTitle().getName(),
                continueSeriesLog == null ? null : continueSeriesLog.getSeasonNumber(),
                continueSeriesLog == null ? null : continueSeriesLog.getEpisodeNumber(),
                buildSeasonalRecap(logs, now, YEAR_END_RECAP_KEY.equals(requestedRecap))
        );
    }

    static boolean isH1RecapVisible(LocalDate today) {
        return !today.isBefore(H1_RECAP_VISIBLE_FROM) && today.isBefore(H1_RECAP_VISIBLE_UNTIL);
    }

    private SeasonalRecapDto buildSeasonalRecap(
            List<WatchLogEntity> logs, OffsetDateTime now, boolean yearEnd
    ) {
        LocalDate today = now.toLocalDate();
        boolean visible = yearEnd
                ? !now.isBefore(yearEndRecapVisibleFrom) && now.isBefore(YEAR_END_RECAP_VISIBLE_UNTIL)
                : isH1RecapVisible(today);
        if (!visible) return null;

        LocalDate start = LocalDate.of(2026, 1, 1);
        LocalDate endExclusive = LocalDate.of(2026, 7, 1);
        if (yearEnd) {
            endExclusive = today.isBefore(YEAR_END_RECAP_RECORDS_UNTIL)
                    ? today.plusDays(1)
                    : YEAR_END_RECAP_RECORDS_UNTIL;
        }
        List<WatchLogEntity> recapLogs = recapLogs(logs, start, endExclusive, yearEnd);
        if (recapLogs.isEmpty()) return null;

        Map<String, Integer> typeCounts = new HashMap<>();
        Map<String, Integer> placeCounts = new HashMap<>();
        Map<String, Integer> occasionCounts = new HashMap<>();
        Map<UUID, PosterAccumulator> posterCounts = yearEnd ? new LinkedHashMap<>() : new HashMap<>();
        int doneCount = 0;
        int noteCount = 0;

        for (WatchLogEntity log : recapLogs) {
            if (log.getStatus() == Status.DONE) {
                doneCount += 1;
            }
            if (log.getNote() != null && !log.getNote().trim().isEmpty()) {
                noteCount += 1;
            }
            if (log.getTitle() != null && log.getTitle().getType() != null) {
                typeCounts.merge(log.getTitle().getType().name(), 1, Integer::sum);
            }
            if (log.getPlace() != null) {
                placeCounts.merge(log.getPlace().name(), 1, Integer::sum);
            }
            if (log.getOccasion() != null) {
                occasionCounts.merge(log.getOccasion().name(), 1, Integer::sum);
            }

            accumulatePoster(posterCounts, log);
        }

        if (yearEnd) {
            for (TitleType type : TitleType.values()) {
                typeCounts.putIfAbsent(type.name(), 0);
            }
        }
        int total = recapLogs.size();

        return new SeasonalRecapDto(
                yearEnd ? YEAR_END_RECAP_KEY : "2026-H1",
                start.toString(),
                endExclusive.minusDays(1).toString(),
                total,
                yearEnd ? topCount(typeCounts).label() : topKey(typeCounts),
                yearEnd ? topCount(placeCounts).label() : topKey(placeCounts),
                yearEnd ? topCount(occasionCounts).label() : topKey(occasionCounts),
                pct(doneCount, total),
                pct(noteCount, total),
                yearEnd ? takePosters(posterCounts.values().stream()) : topPosters(posterCounts),
                yearEnd ? Map.copyOf(typeCounts) : null
        );
    }

    private List<WatchLogEntity> recapLogs(
            List<WatchLogEntity> logs, LocalDate start, LocalDate endExclusive, boolean yearEnd
    ) {
        Stream<WatchLogEntity> datedLogs = logs.stream().filter(log -> {
            OffsetDateTime watchedAt = log.getWatchedAt();
            if (watchedAt == null) return false;
            LocalDate watchedDate = watchedAt.atZoneSameInstant(KST).toLocalDate();
            return !watchedDate.isBefore(start) && watchedDate.isBefore(endExclusive);
        });
        if (!yearEnd) return datedLogs.toList();
        return datedLogs
                .filter(log -> log.getStatus() == Status.DONE || log.getStatus() == Status.IN_PROGRESS)
                .sorted(YEAR_END_POSTER_ORDER)
                .toList();
    }

    private static double positiveRating(WatchLogEntity log) {
        double rating = log.getRating() == null ? 0 : log.getRating().doubleValue();
        return rating >= 3 ? rating : 0;
    }

    private static long watchedAtMillis(WatchLogEntity log) {
        return log.getWatchedAt().toInstant().toEpochMilli();
    }

    private void accumulatePoster(Map<UUID, PosterAccumulator> posterCounts, WatchLogEntity log) {
        if (log.getTitle() == null) return;
        UUID titleId = log.getTitle().getId();
        String preferredPoster = firstNonBlank(log.getSeasonPosterUrl(), log.getTitle().getPosterUrl());
        PosterAccumulator accumulator = posterCounts.computeIfAbsent(
                titleId,
                ignored -> new PosterAccumulator(
                        titleId,
                        log.getTitle().getName(),
                        log.getTitle().getType() == null ? "-" : log.getTitle().getType().name()
                )
        );
        accumulator.count += 1;
        if (accumulator.posterUrl == null && preferredPoster != null) {
            accumulator.posterUrl = preferredPoster;
        }
        if (log.getRating() != null) {
            accumulator.addRating(log.getRating().doubleValue());
        }
        OffsetDateTime watchedAt = log.getWatchedAt();
        if (watchedAt != null && (accumulator.lastLoggedAt == null || watchedAt.isAfter(accumulator.lastLoggedAt))) {
            accumulator.lastLoggedAt = watchedAt;
        }
    }

    private List<SeasonalRecapPosterDto> topPosters(Map<UUID, PosterAccumulator> posterCounts) {
        return takePosters(posterCounts.values().stream().sorted(this::comparePoster));
    }

    private List<SeasonalRecapPosterDto> takePosters(Stream<PosterAccumulator> postersInPriorityOrder) {
        return postersInPriorityOrder
                .limit(6)
                .map(item -> new SeasonalRecapPosterDto(
                        item.titleId,
                        item.title,
                        item.titleType,
                        item.posterUrl,
                        item.count,
                        item.lastLoggedAt
                ))
                .toList();
    }

    private int comparePoster(PosterAccumulator a, PosterAccumulator b) {
        int posterCompare = Boolean.compare(b.posterUrl != null, a.posterUrl != null);
        if (posterCompare != 0) return posterCompare;
        int ratingPresenceCompare = Boolean.compare(b.bestRating != null, a.bestRating != null);
        if (ratingPresenceCompare != 0) return ratingPresenceCompare;
        if (a.bestRating != null && b.bestRating != null) {
            int ratingCompare = Double.compare(b.bestRating, a.bestRating);
            if (ratingCompare != 0) return ratingCompare;
            int ratedCountCompare = Integer.compare(b.ratedCount, a.ratedCount);
            if (ratedCountCompare != 0) return ratedCountCompare;
        }
        int countCompare = Integer.compare(b.count, a.count);
        if (countCompare != 0) return countCompare;
        if (a.lastLoggedAt == null && b.lastLoggedAt == null) return 0;
        if (a.lastLoggedAt == null) return 1;
        if (b.lastLoggedAt == null) return -1;
        return b.lastLoggedAt.compareTo(a.lastLoggedAt);
    }

    private String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) return primary;
        if (fallback != null && !fallback.isBlank()) return fallback;
        return null;
    }

    private static class PosterAccumulator {
        private final UUID titleId;
        private final String title;
        private final String titleType;
        private String posterUrl;
        private int count;
        private OffsetDateTime lastLoggedAt;
        private Double bestRating;
        private int ratedCount;

        private PosterAccumulator(UUID titleId, String title, String titleType) {
            this.titleId = titleId;
            this.title = title;
            this.titleType = titleType;
        }

        private void addRating(double rating) {
            ratedCount += 1;
            if (bestRating == null || rating > bestRating) {
                bestRating = rating;
            }
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminAnalyticsOverviewDto adminOverview(String token, int days, LocalDate end) {
        verifyAdminToken(token);
        var now = OffsetDateTime.now(reportClock.withZone(KST));
        var windows = analyticsMetricsQuery.acquisitionCalendarWindows(days, now);
        var completed = end == null ? null : completedWindow(days, end, now);
        var from = completed == null ? windows.periodFrom() : completed.from();
        var to = completed == null ? windows.to() : completed.to();

        AnalyticsMetricsQuery.PeriodSummary period = analyticsMetricsQuery.summarize(from, to);
        AnalyticsMetricsQuery.PeriodSummary today = analyticsMetricsQuery.summarize(windows.todayFrom(), windows.to());
        var from7Days = completed == null ? windows.last7DaysFrom() : to.minusDays(7);
        var from30Days = completed == null ? windows.last30DaysFrom() : to.minusDays(30);
        AnalyticsMetricsQuery.PeriodSummary last7Days = analyticsMetricsQuery.summarize(from7Days, to);
        AnalyticsMetricsQuery.PeriodSummary last30Days = analyticsMetricsQuery.summarize(from30Days, to);

        List<AdminPlatformSummaryDto> platforms = analyticsMetricsQuery.summarizePlatforms(from, to).stream()
                .map(summary -> new AdminPlatformSummaryDto(
                        summary.platform(),
                        summary.events(),
                        summary.activeUsers(),
                        summary.rawAppOpenEvents(),
                        summary.appOpenSessions(),
                        summary.activeClients(),
                        summary.qualifiedActors()
                ))
                .toList();
        List<AdminDimensionSummaryDto> deviceTypes = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAppOpenDimension("deviceType", from, to)
        );
        List<AdminDimensionSummaryDto> osFamilies = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAppOpenDimension("osFamily", from, to)
        );
        List<AdminDimensionSummaryDto> browserFamilies = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAppOpenDimension("browserFamily", from, to)
        );
        List<AdminDimensionSummaryDto> installStates = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAppOpenDimension("installState", from, to)
        );
        List<AdminDimensionSummaryDto> domains = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAppOpenDimension("hostname", from, to)
        );
        List<AdminDimensionSummaryDto> iosAppVersions = mapDimensionSummaries(
                analyticsMetricsQuery.summarizePlatformAppOpenDimension("ios_native", "appVersion", from, to)
        );
        List<AdminDimensionSummaryDto> iosBuildNumbers = mapDimensionSummaries(
                analyticsMetricsQuery.summarizePlatformAppOpenDimension("ios_native", "buildNumber", from, to)
        );
        List<AdminDimensionSummaryDto> androidAppVersions = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAndroidAppOpenDimension("androidAppVersion", from, to)
        );
        List<AdminDimensionSummaryDto> androidAppVersionCodes = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAndroidAppOpenDimension("androidAppVersionCode", from, to)
        );
        List<AdminDimensionSummaryDto> androidTwaSignals = mapDimensionSummaries(
                analyticsMetricsQuery.summarizeAndroidAppOpenDimension("androidTwaSignal", from, to)
        );

        List<AdminEventBreakdownDto> eventBreakdown = analyticsMetricsQuery.summarizeEventBreakdown(from, to).stream()
                .map(summary -> new AdminEventBreakdownDto(
                        summary.eventName(),
                        summary.events(),
                        summary.actors()
                ))
                .toList();
        List<AdminDailyAnalyticsDto> daily = analyticsMetricsQuery.summarizeDaily(from, to).stream()
                .map(summary -> new AdminDailyAnalyticsDto(
                        summary.day(),
                        summary.events(),
                        summary.appOpenActors(),
                        summary.reach().titleSearchActors(),
                        summary.reach().titleSelectActors(),
                        summary.reach().loginActors(),
                        summary.reach().firstLogCreateActors(),
                        summary.reach().logCreateActors(),
                        summary.activity(),
                        summary.reach()
                ))
                .toList();

        AdminActivitySummaryDto activity = new AdminActivitySummaryDto(
                period.activity(),
                today.activity(),
                last7Days.activity(),
                last30Days.activity()
        );

        return new AdminAnalyticsOverviewDto(
                windows.days(),
                from,
                to,
                period.events(),
                today.appOpenActors(),
                last7Days.appOpenActors(),
                last30Days.appOpenActors(),
                period.appOpenActors(),
                period.reach().titleSearchActors(),
                period.reach().titleSelectActors(),
                period.reach().loginActors(),
                period.reach().firstLogCreateActors(),
                period.reach().logCreateActors(),
                platforms,
                deviceTypes,
                osFamilies,
                browserFamilies,
                installStates,
                domains,
                iosAppVersions,
                iosBuildNumbers,
                androidAppVersions,
                androidAppVersionCodes,
                androidTwaSignals,
                eventBreakdown,
                daily,
                activity,
                period.reach(),
                analyticsMetricsQuery.summarizeResolvedPlatforms(from, to).stream()
                        .map(summary -> new AdminPlatformSummaryDto(summary.platform(), summary.events(), summary.activeUsers(),
                                summary.rawAppOpenEvents(), summary.appOpenSessions(), summary.activeClients(),
                                summary.qualifiedActors())).toList(),
                windows.todayFrom(),
                windows.to()
        );
    }

    @Transactional(readOnly = true)
    public AdminAcquisitionAnalyticsDto adminAcquisition(String token, int days) {
        return adminAcquisition(token, days, null);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminAcquisitionAnalyticsDto adminAcquisition(String token, int days, LocalDate end) {
        verifyAdminToken(token);
        var now = OffsetDateTime.now(reportClock.withZone(KST));
        var window = completedWindow(days, end, now);
        var legacy = end == null ? analyticsMetricsQuery.acquisitionCalendarWindows(days, now) : null;
        var from = legacy == null ? window.from() : legacy.periodFrom();
        var to = legacy == null ? window.to() : legacy.to();
        var result = acquisitionAnalyticsQuery.summarize(from, to);

        return new AdminAcquisitionAnalyticsDto(
                days,
                from,
                to,
                mapAcquisitionSummary(result.summary()),
                mapAcquisitionDimensions(result.byChannel()),
                mapAcquisitionDimensions(result.bySource()),
                mapAcquisitionDimensions(result.byLandingPath()),
                mapAcquisitionDimensions(result.byLocale()),
                mapAcquisitionDimensions(result.byCampaign()),
                result.daily().stream()
                        .map(row -> new AdminAcquisitionDailyDto(
                                row.day(),
                                row.metrics().sessions(),
                                row.metrics().engagedSessions(),
                                row.metrics().firstLogSessions(),
                                row.metrics().logCreateSessions()
                        ))
                        .toList(),
                result.orphanConversionSessions()
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminLaunchAnalyticsDto adminLaunches(String token, int days, LocalDate end) {
        verifyAdminToken(token);
        if (!Set.of(14, 28, 30).contains(days)) {
            throw new AdminAnalyticsRequestException("unsupported_launch_window");
        }
        var window = AdminAnalyticsWindow.completed(days, end, OffsetDateTime.now(reportClock.withZone(KST)));
        return launchAnalytics.summarize(window);
    }

    private AdminAnalyticsWindow completedWindow(int days, LocalDate end, OffsetDateTime now) {
        if (!Set.of(7, 14, 28, 30, 90, 180).contains(days)) {
            throw new AdminAnalyticsRequestException("unsupported_analytics_window");
        }
        return AdminAnalyticsWindow.completed(days, end, now);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminRetentionDto adminRetention(String token, String days, String end, String scope) {
        verifyAdminToken(token);
        return retentionAnalytics.summarize(AdminRetentionRequest.parse(days, end, scope,
                OffsetDateTime.now(reportClock.withZone(KST))));
    }

    @Transactional(readOnly = true)
    public AdminCuratedAnalyticsDto adminCuratedAnalytics(String token, int days) {
        verifyAdminToken(token);
        if (!Set.of(7, 30, 90, 180).contains(days)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "days must be one of 7, 30, 90, or 180"
            );
        }
        AnalyticsMetricsQuery.CalendarWindows windows = analyticsMetricsQuery.calendarWindows(
                days,
                OffsetDateTime.now(ZoneId.of("Asia/Seoul"))
        );
        CuratedAnalyticsQuery.Summary summary = curatedAnalyticsQuery.summarize(
                windows.periodFrom(),
                windows.to()
        );
        return new AdminCuratedAnalyticsDto(
                windows.days(),
                windows.periodFrom(),
                windows.to(),
                summary.impressions(),
                summary.opens(),
                summary.humanActions(),
                summary.humanActionActors()
        );
    }

    @Transactional(readOnly = true)
    public AdminCalendarAnalyticsDto adminCalendarAnalytics(String token, LocalDate end, String platform) {
        verifyAdminToken(token);
        if (platform != null && !CalendarAnalytics.isNativePlatform(platform)) {
            throw new IllegalArgumentException("platform must be a native calendar platform");
        }
        var window = AdminAnalyticsWindow.completed(28, end, OffsetDateTime.now(reportClock.withZone(KST)));
        if (platform != null) {
            return analyticsMetricsQuery.summarizeCalendar(window.from(), window.to(), platform);
        }
        var legacy = end == null ? analyticsMetricsQuery.summarizeCalendar(window.from(), window.to())
                : launchAnalytics.calendarSummary(window);
        return new AdminCalendarAnalyticsDto(legacy.from(), legacy.to(), legacy.calendarEntryActors(),
                legacy.calendarOpenActors(), legacy.calendarMonthChangeActors(), legacy.calendarDaySelectActors(),
                legacy.recallEligibleActors(), legacy.recallIneligibleActors(), legacy.recallUnknownActors(),
                legacy.recallImpressionActors(), legacy.recallDetailOpenActors(), AdminLaunchAnalyticsQuery.nativeCalendar());
    }

    @Transactional(readOnly = true)
    public List<AdminEventRowDto> adminRecentEvents(
            String token,
            int days,
            int limit,
            String eventName,
            String platform,
            LocalDate end
    ) {
        verifyAdminToken(token);

        int safeDays = Math.max(1, Math.min(days, 90));
        int safeLimit = Math.max(1, Math.min(limit, 500));
        var now = OffsetDateTime.now(reportClock.withZone(KST));
        var legacy = end == null ? analyticsMetricsQuery.calendarWindows(safeDays, now) : null;
        var window = AdminAnalyticsWindow.completed(safeDays, end, now);
        var from = legacy == null ? window.from() : legacy.periodFrom();
        var to = legacy == null ? window.to() : legacy.to();
        String normalizedEventName = eventName == null || eventName.isBlank() ? null : eventName.trim();
        String normalizedPlatform = platform == null || platform.isBlank() ? null : platform.trim();

        return jdbcTemplate.query(AnalyticsObservation.EVENT_EXCLUSIONS + """
                select
                    event_id,
                    user_id,
                    session_id,
                    event_name,
                    platform,
                    client_version,
                    properties::text as properties,
                    occurred_at,
                    created_at
                from analytics_events e
                where occurred_at >= ?
                  and occurred_at < ?
                  and (cast(? as text) is null or event_name = cast(? as text))
                  and (cast(? as text) is null or platform = cast(? as text))
                  and
                """ + AnalyticsObservation.EVENT_FILTER + """
                order by occurred_at desc
                limit ?
                """,
                (rs, rowNum) -> new AdminEventRowDto(
                        rs.getObject("event_id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getString("session_id"),
                        rs.getString("event_name"),
                        rs.getString("platform"),
                        rs.getString("client_version"),
                        rs.getString("properties"),
                        rs.getObject("occurred_at", OffsetDateTime.class),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                observation.parameters(from, to, normalizedEventName, normalizedEventName,
                        normalizedPlatform, normalizedPlatform, safeLimit)
        );
    }

    private List<AdminDimensionSummaryDto> mapDimensionSummaries(
            List<AnalyticsMetricsQuery.DimensionSummary> summaries
    ) {
        return summaries.stream()
                .map(summary -> new AdminDimensionSummaryDto(
                        summary.key(),
                        summary.events(),
                        summary.activeUsers(),
                        summary.appOpenSessions(),
                        summary.activeClients()
                ))
                .toList();
    }

    private AdminAcquisitionSummaryDto mapAcquisitionSummary(AcquisitionAnalyticsQuery.Metrics metrics) {
        return new AdminAcquisitionSummaryDto(
                metrics.sessions(),
                metrics.engagedSessions(),
                metrics.firstLogSessions(),
                metrics.logCreateSessions()
        );
    }

    private List<AdminAcquisitionDimensionDto> mapAcquisitionDimensions(
            List<AcquisitionAnalyticsQuery.DimensionMetrics> dimensions
    ) {
        return dimensions.stream()
                .map(row -> new AdminAcquisitionDimensionDto(
                        row.key(),
                        row.metrics().sessions(),
                        row.metrics().engagedSessions(),
                        row.metrics().firstLogSessions(),
                        row.metrics().logCreateSessions()
                ))
                .toList();
    }

    private void verifyAdminToken(String token) {
        if (adminAnalyticsToken == null || adminAnalyticsToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Admin analytics token is not configured");
        }
        if (!adminAnalyticsToken.equals(token)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private double pct(int numerator, int denominator) {
        if (denominator == 0) return 0;
        return Math.round((numerator * 1000.0) / denominator) / 10.0;
    }

    private String topKey(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("-");
    }

    private TopCount topCount(Map<String, Integer> counts) {
        return counts.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .map(entry -> new TopCount(entry.getKey(), entry.getValue()))
                .findFirst()
                .orElse(new TopCount("-", 0));
    }

    private Streak calculateStreak(Set<LocalDate> activeDays, LocalDate today) {
        if (activeDays.isEmpty()) {
            return new Streak(0, 0);
        }

        List<LocalDate> sorted = activeDays.stream().sorted().toList();
        int longest = 1;
        int run = 1;
        for (int i = 1; i < sorted.size(); i += 1) {
            if (sorted.get(i - 1).plusDays(1).equals(sorted.get(i))) {
                run += 1;
                longest = Math.max(longest, run);
            } else {
                run = 1;
            }
        }

        int current = 0;
        LocalDate anchor = activeDays.contains(today) ? today : (activeDays.contains(today.minusDays(1)) ? today.minusDays(1) : null);
        if (anchor != null) {
            LocalDate cursor = anchor;
            while (activeDays.contains(cursor)) {
                current += 1;
                cursor = cursor.minusDays(1);
            }
        }

        return new Streak(current, longest);
    }

    private record TopCount(String label, int count) {}

    private record Streak(int currentDays, int longestDays) {}
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminMigrationStatusDto adminMigrationStatus(String token) {
        verifyAdminToken(token);
        var now = OffsetDateTime.now(reportClock.withZone(KST));
        var totals = jdbcTemplate.queryForObject(
                AnalyticsObservation.EVENT_EXCLUSIONS + AnalyticsObservation.ELIGIBLE_WATCH_LOGS + """
                , eligible_active_users as (
                    select user_id from eligible_watch_logs
                    where user_id is not null group by user_id having count(*) >= 2
                ), completed_accounts as (
                    select distinct e.user_id from analytics_events e join eligible_active_users eligible using (user_id)
                    where e.event_name = 'migration_complete' and e.occurred_at < ? and
                """ + AnalyticsObservation.EVENT_FILTER + """
                )
                select count(*) as total, count(completed.user_id) as migrated
                from eligible_active_users eligible
                left join completed_accounts completed using (user_id)
                """, (row, index) -> new MigrationTotals(row.getLong("total"), row.getLong("migrated")),
                observation.parameters(now));

        LocalDate firstRecentDay = now.toLocalDate().minusDays(13);
        List<AdminMigrationStatusDto.DailyCount> recent = jdbcTemplate.query(AnalyticsObservation.EVENT_EXCLUSIONS + """
                select (e.occurred_at at time zone 'Asia/Seoul')::date as day, count(*) as cnt
                from analytics_events e
                where e.event_name = 'migration_complete' and e.occurred_at >= ? and e.occurred_at < ? and
                """ + AnalyticsObservation.EVENT_FILTER + """
                group by 1 order by day desc
                """, (row, index) -> new AdminMigrationStatusDto.DailyCount(row.getObject("day", LocalDate.class),
                        row.getLong("cnt")),
                observation.parameters(AdminAnalyticsWindow.midnight(firstRecentDay), now));

        double rate = totals.total() == 0 ? 0.0 : Math.round(totals.migrated() * 1000.0 / totals.total()) / 10.0;
        return new AdminMigrationStatusDto(totals.total(), totals.migrated(), totals.total() - totals.migrated(), rate, recent, now);
    }

    private record MigrationTotals(long total, long migrated) {}

}
