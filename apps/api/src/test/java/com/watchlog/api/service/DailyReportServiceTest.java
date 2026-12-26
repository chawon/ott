package com.watchlog.api.service;

import com.watchlog.api.dto.AdminActivityWindowDto;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Card;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Metric;
import com.watchlog.api.dto.AdminReachSummaryDto;
import com.watchlog.api.dto.DailyReportDto;
import com.watchlog.api.dto.ReportDeliveryDto;
import com.watchlog.api.notify.TelegramAdminLinks;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DailyReportServiceTest {
    private static final LocalDate DAY = LocalDate.parse("2026-12-27");

    @Test
    void preservesTheMeaningOfTrafficAndMarksCurrentInfrastructure() {
        var generated = OffsetDateTime.parse("2026-12-30T14:35:00+09:00");
        var start = AdminAnalyticsWindow.midnight(DAY);
        var end = start.plusDays(1);
        var mean = BigDecimal.ONE;
        var measured = new Metric(3, "partial_window", DAY, null, null, null);
        var missing = new Metric(null, "not_collected", null, "mcp_read_activity_not_collected", null, null);
        var report = new DailyReportDto(DAY.toString(), generated,
                new DailyReportDto.CloudflareStatsDto(1_105, 8, 248, null),
                new DailyReportDto.Ga4StatsDto(20, 15, 30, 4, null),
                new DailyReportDto.InternalStatsDto(8, 7, 6, 5, 4, 3, 2,
                        new AdminActivityWindowDto(12, 10, 9, 8), new AdminReachSummaryDto(7, 6, 5, 4, 3)),
                new DailyReportDto.K8sStatusDto(List.of(
                        new DailyReportDto.PodStatusDto("ott-api-synthetic", "Running", "abcdef0", "10m", "512Mi", true)), null),
                new DailyReportDto.Window(start, end),
                new DailyReportDto.Previous7Days(start.minusDays(7), start, new DailyReportDto.Average(mean, mean, mean, mean, mean, mean)),
                List.of(), Map.of("oauthAccounts", measured, "returnSessions", measured, "promptCopies", measured,
                        "mcpReadAccounts", missing, "mcpReturnAfter7DaysAccounts", missing),
                new DailyReportDto.FeedbackOnDate(2), new DailyReportDto.CurrentStatus(generated, 3, 1, "abcdef0"),
                new ReportDeliveryDto.Snapshot(ReportDeliveryDto.State.NOT_ATTEMPTED, null));
        var signals = Map.of("calendar", "openActors", "story_ticket", "firstSaveSessions", "home", "firstSaveDbAccounts",
                "first_book", "firstBookSaveSessions", "store", "clickSessions", "ai", "returnSessions", "year_end_recap", "generateActors")
                .entrySet().stream().map(entry -> new Card(entry.getKey(), 14, start, end, "partial_window", DAY, null,
                        Map.of(entry.getValue(), measured), Map.of())).toList();

        assertThat(BriefingMessage.daily(report, signals))
                .contains("요청 1,105 · 방문 8 · 페이지뷰 248", "GA4 잠정치", "이후 보정될 수 있어요")
                .contains("운영 상태 · 14:35 KST 현재", "K8s ✅ 정상 [abcdef0]", "미답변 문의 3건 · ⚠️ 24시간 이상 1건")
                .contains("MCP 성공 조회 미측정", "3 (부분 수집)", "달력 고정 28일")
                .doesNotContain("방문자", "ott-api-synthetic", "512Mi");
    }

    @Test
    void acceptsOnlyClosedIsoDaysAndExplicitForce() {
        var today = LocalDate.parse("2026-12-30");
        assertThat(AdminReportDates.daily(null, today)).isEqualTo(today.minusDays(1));
        assertThat(AdminReportDates.daily("2026-12-27", today)).isEqualTo(DAY);
        assertThat(AdminReportDates.weekly(null, today)).isEqualTo(today.minusDays(2));
        for (String date : List.of("0000-01-01", "-0001-01-01", "2026-02-29", "2026-12-30", "2026-12-31",
                "2026-12-27,2026-12-28")) {
            assertThatThrownBy(() -> AdminReportDates.daily(date, today)).hasMessage("invalid_report_date");
        }
        for (String date : List.of("0000-01-03", "2026-12-27", "2027-01-04")) {
            assertThatThrownBy(() -> AdminReportDates.weekly(date, today)).hasMessage("invalid_report_week_end");
        }
        assertThat(AdminReportDates.force("true")).isTrue();
        assertThat(AdminReportDates.force(null)).isFalse();
        assertThatThrownBy(() -> AdminReportDates.force("yes")).hasMessage("invalid_report_force");
    }

    @Test
    void schedulesAndAdminLinksUseExplicitTimeZonesAndFixedDates() throws NoSuchMethodException {
        var daily = DailyReportService.class.getMethod("scheduledSend").getAnnotation(Scheduled.class);
        var weekly = DailyReportService.class.getMethod("scheduledWeeklySend").getAnnotation(Scheduled.class);
        assertThat(daily.zone()).isEqualTo("UTC");
        assertThat(daily.cron()).isEqualTo("${report.schedule:0 0 0 * * *}");
        assertThat(weekly.zone()).isEqualTo("Asia/Seoul");
        assertThat(weekly.cron()).isEqualTo("0 5 9 * * MON");
        assertThat(new TelegramAdminLinks(false, "https://admin.example.test").daily(DAY)).isEmpty();
        assertThat(new TelegramAdminLinks(true, "http://admin.example.test").weekly(DAY.plusDays(1))).isEmpty();
        assertThat(new TelegramAdminLinks(true, "https://user@admin.example.test").daily(DAY)).isEmpty();
        var links = new TelegramAdminLinks(true, "https://admin.example.test/");
        assertThat(links.daily(DAY).toString()).contains("/admin?date=2026-12-27", "days=14&end=2026-12-28");
        assertThat(links.weekly(DAY.plusDays(1)).toString()).contains("/admin?date=2026-12-27", "days=28&end=2026-12-28");
    }

    @Test
    void reportsGa4OnlyWhenTheProviderConfirmsTheKstReportingDay() {
        var service = new GoogleAnalyticsService();
        assertThat(service.parseResponse(Map.of("metadata", Map.of("timeZone", "America/Los_Angeles"))).error()).isNotNull();
        assertThat(service.parseResponse(Map.of("metadata", Map.of("timeZone", "Asia/Seoul"))).error()).isNull();
        assertThat(service.parseResponse(Map.of()).error()).isNotNull();
    }
}
