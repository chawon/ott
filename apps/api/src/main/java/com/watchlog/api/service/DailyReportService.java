package com.watchlog.api.service;

import com.watchlog.api.dto.DailyReportDto;
import com.watchlog.api.dto.DailyReportDto.CurrentStatus;
import com.watchlog.api.dto.DailyReportDto.FeedbackOnDate;
import com.watchlog.api.dto.ReportDeliveryDto;
import com.watchlog.api.dto.ReportDeliveryDto.State;
import com.watchlog.api.dto.ReportDeliveryDto.Type;
import com.watchlog.api.notify.TelegramAdminLinks;
import com.watchlog.api.notify.TelegramDelivery;
import com.watchlog.api.service.BriefingDeliveryRecords.Attempt;
import com.watchlog.api.service.BriefingDeliveryRecords.Existing;
import com.watchlog.api.service.BriefingDeliveryRecords.Key;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.watchlog.api.service.AdminAnalyticsWindow.KST;

@Service
public class DailyReportService {
    private static final Logger log = LoggerFactory.getLogger(DailyReportService.class);

    private final AdminBriefingAnalytics analytics;
    private final CloudflareAnalyticsService cloudflare;
    private final GoogleAnalyticsService ga4;
    private final KubernetesStatusService kubernetes;
    private final BriefingDeliveryRecords records;
    private final TelegramDelivery delivery;
    private final TelegramAdminLinks links;
    private final String adminToken;
    private final String apiVersion;
    private final boolean weeklyEnabled;
    private final Clock clock;

    @Autowired
    DailyReportService(AdminBriefingAnalytics analytics, CloudflareAnalyticsService cloudflare, GoogleAnalyticsService ga4,
                       KubernetesStatusService kubernetes, BriefingDeliveryRecords records, TelegramDelivery delivery,
                       TelegramAdminLinks links, @Value("${admin.analytics.token:}") String adminToken,
                       @Value("${info.app.version:dev}") String apiVersion,
                       @Value("${WEEKLY_REPORT_SCHEDULE_ENABLED:false}") boolean weeklyEnabled) {
        this(analytics, cloudflare, ga4, kubernetes, records, delivery, links, adminToken, apiVersion, weeklyEnabled,
                Clock.system(KST));
    }

    DailyReportService(AdminBriefingAnalytics analytics, CloudflareAnalyticsService cloudflare, GoogleAnalyticsService ga4,
                       KubernetesStatusService kubernetes, BriefingDeliveryRecords records, TelegramDelivery delivery,
                       TelegramAdminLinks links, String adminToken, String apiVersion, boolean weeklyEnabled, Clock clock) {
        this.analytics = analytics;
        this.cloudflare = cloudflare;
        this.ga4 = ga4;
        this.kubernetes = kubernetes;
        this.records = records;
        this.delivery = delivery;
        this.links = links;
        this.adminToken = adminToken;
        this.apiVersion = apiVersion;
        this.weeklyEnabled = weeklyEnabled;
        this.clock = clock.withZone(KST);
    }

    public DailyReportDto buildReport(String rawDate) {
        var date = AdminReportDates.daily(rawDate, LocalDate.now(clock));
        return daily(date, false).report();
    }

    public ReportDeliveryDto sendDaily(String rawDate, String force) {
        var date = AdminReportDates.daily(rawDate, LocalDate.now(clock));
        return send(new Key(Type.DAILY, date), true, AdminReportDates.force(force));
    }

    public ReportDeliveryDto sendWeekly(String rawEnd, String force) {
        var end = AdminReportDates.weekly(rawEnd, LocalDate.now(clock));
        return send(new Key(Type.WEEKLY, end), true, AdminReportDates.force(force));
    }

    public void verifyToken(String token) {
        if (adminToken.isBlank() || !adminToken.equals(token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid admin token");
        }
    }

    @Scheduled(cron = "${report.schedule:0 0 0 * * *}", zone = "UTC")
    public void scheduledSend() {
        send(new Key(Type.DAILY, LocalDate.now(clock).minusDays(1)), false, false);
    }

    @Scheduled(cron = "0 5 9 * * MON", zone = "Asia/Seoul")
    public void scheduledWeeklySend() {
        if (weeklyEnabled) {
            send(new Key(Type.WEEKLY, AdminReportDates.weekly(null, LocalDate.now(clock))), false, false);
        }
    }

    private ReportDeliveryDto send(Key key, boolean manual, boolean force) {
        return switch (records.reserve(key, manual, force)) {
            case Existing existing -> existing.result();
            case Attempt attempt -> dispatch(attempt);
        };
    }

    private ReportDeliveryDto dispatch(Attempt attempt) {
        if (!delivery.isConfigured()) {
            return records.complete(attempt, () -> State.FAILED_BEFORE_SEND);
        }
        Message message;
        try {
            message = prepare(attempt.key());
        } catch (RuntimeException failure) {
            log.warn("Telegram briefing preparation failed ({})", attempt.key().type());
            return records.complete(attempt, () -> State.FAILED_BEFORE_SEND);
        }
        return records.complete(attempt, () -> {
            var outcome = delivery.send(message.text(), message.options());
            if (outcome == TelegramDelivery.Outcome.SENT) {
                log.info("Telegram briefing sent ({})", attempt.key().type());
            } else {
                log.warn("Telegram briefing delivery did not confirm success ({}, {})", attempt.key().type(), outcome);
            }
            return switch (outcome) {
                case SENT -> State.SENT;
                case DISABLED, CONNECTION_FAILED -> State.FAILED_BEFORE_SEND;
                case REJECTED, RECEIVER_ERROR, TIMEOUT, TRANSPORT_ERROR -> State.DELIVERY_UNKNOWN;
            };
        });
    }

    private Message prepare(Key key) {
        var options = new LinkedHashMap<String, Object>();
        options.put("parse_mode", "HTML");
        if (key.type() == Type.WEEKLY) {
            options.putAll(links.weekly(key.date()));
            return new Message(BriefingMessage.weekly(analytics.weekly(key.date(), OffsetDateTime.now(clock))), options);
        }
        var day = daily(key.date(), true);
        options.putAll(links.daily(key.date()));
        return new Message(BriefingMessage.daily(day.report(), day.analytics().signals()), options);
    }

    private Day daily(LocalDate date, boolean includeLaunchSignals) {
        var cf = cloudflare.fetchDay(date);
        var externalAnalytics = ga4.fetchDay(date);
        var infrastructure = kubernetes.fetchStatus();
        var generatedAt = OffsetDateTime.now(clock);
        var stats = analytics.daily(date, generatedAt, includeLaunchSignals);
        var window = new DailyReportDto.Window(AdminAnalyticsWindow.midnight(date), AdminAnalyticsWindow.midnight(date.plusDays(1)));
        var current = new CurrentStatus(generatedAt, stats.feedback().open(), stats.feedback().overdue(), apiVersion);
        var report = new DailyReportDto(date.toString(), generatedAt, cf, externalAnalytics, stats.internal(),
                infrastructure, window, stats.previous7Days(), stats.platforms(), stats.ai(),
                new FeedbackOnDate(stats.feedback().created()), current, records.snapshot(new Key(Type.DAILY, date)));
        return new Day(report, stats);
    }

    private record Day(DailyReportDto report, AdminBriefingAnalytics.Day analytics) {}

    private record Message(String text, Map<String, Object> options) {}
}
