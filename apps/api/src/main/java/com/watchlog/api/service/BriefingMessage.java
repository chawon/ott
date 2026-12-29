package com.watchlog.api.service;

import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Card;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto.Metric;
import com.watchlog.api.dto.AdminPlatformSummaryDto;
import com.watchlog.api.dto.DailyReportDto;
import com.watchlog.api.dto.DailyReportDto.InternalStatsDto;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;

final class BriefingMessage {
    private static final DateTimeFormatter KST_TIME = DateTimeFormatter.ofPattern("HH:mm 'KST'");
    private static final List<Signal> SIGNALS = List.of(
            new Signal("calendar", "달력 열기", "openActors"),
            new Signal("story_ticket", "이야기 티켓 첫 기록", "firstSaveSessions"),
            new Signal("home", "홈 첫 기록", "firstSaveDbAccounts"),
            new Signal("first_book", "첫 책 기록", "firstBookSaveSessions"),
            new Signal("store", "스토어 CTA 클릭", "clickSessions"),
            new Signal("ai", "AI 위젯 귀환", "returnSessions"),
            new Signal("year_end_recap", "연말 결산 만들기", "generateActors"));
    private static final Map<String, String> PLATFORMS = Map.of(
            "web", "Web", "pwa_web", "설치형 Web", "pwa_unclassified", "PWA 분류 미확인",
            "android_twa", "Android TWA", "android_native", "Android 네이티브", "twa_unclassified", "Android 분류 미확인",
            "ios_ipados_native", "iPhone·iPad", "macos_native", "Mac", "apple_unclassified", "Apple 분류 미확인",
            "windows_native", "Windows 네이티브");

    private BriefingMessage() {}

    static String daily(DailyReportDto report, List<Card> signals) {
        var message = new StringBuilder("<b>📊 ottline 모닝 브리핑 (").append(report.date()).append(")</b>\n");
        var previous = report.previous7Days().average();
        var day = report.internal();
        heading(message, "전일 완료 KST · 직전 7일 일평균 대비");
        versus(message, "행동 사용자", day.activity().qualifiedActors(), previous.qualifiedActors());
        versus(message, "실행 세션", day.activity().appOpenSessions(), previous.appOpenSessions());
        versus(message, "첫 기록 사용자", day.firstLogCreateUsers(), previous.firstLogCreateUsers());
        versus(message, "기록 사용자", day.logCreateUsers(), previous.logCreateUsers());
        versus(message, "신규 기록(DB)", day.dbLogCreateCount(), previous.dbLogCreateCount());
        versus(message, "로그인·연결", day.loginUsers(), previous.loginUsers());
        message.append("• 이전 설치판의 로그인 이벤트에는 신규 세션 생성이 포함될 수 있어요.\n");
        traffic(message, report);
        platforms(message, report.resolvedPlatforms(), day.activity().appOpenSessions(), false);
        ai(message, report.aiActivity());
        signals(message, "관찰 중 · 완료 14일", signals);
        current(message, report);
        return message.toString();
    }

    static String weekly(AdminBriefingAnalytics.Week report) {
        var end = report.window().end();
        var message = new StringBuilder("<b>📊 ottline 주간 브리핑 (")
                .append(report.window().start()).append(" ~ ").append(end.minusDays(1)).append(" KST)</b>\n");
        var current = report.latest();
        var previous = report.previous();
        heading(message, "직전 완료 7일 · 그 전주 대비");
        versus(message, "행동 사용자", current.activity().qualifiedActors(), BigDecimal.valueOf(previous.activity().qualifiedActors()));
        versus(message, "실행 세션", current.activity().appOpenSessions(), BigDecimal.valueOf(previous.activity().appOpenSessions()));
        versus(message, "첫 기록 사용자", current.firstLogCreateUsers(), BigDecimal.valueOf(previous.firstLogCreateUsers()));
        versus(message, "기록 사용자", current.logCreateUsers(), BigDecimal.valueOf(previous.logCreateUsers()));
        versus(message, "신규 기록(DB)", current.dbLogCreateCount(), BigDecimal.valueOf(previous.dbLogCreateCount()));
        versus(message, "로그인·연결", current.loginUsers(), BigDecimal.valueOf(previous.loginUsers()));
        message.append("• 이전 설치판의 로그인 이벤트에는 신규 세션 생성이 포함될 수 있어요.\n");
        platforms(message, report.platforms(), current.activity().appOpenSessions(), true);
        ai(message, report.ai());
        heading(message, "직전 완료 28일 · " + end.minusDays(28) + " ~ " + end.minusDays(1));
        var last28 = report.last28();
        message.append("• 행동 사용자 ").append(fmt(last28.activity().qualifiedActors()))
                .append(" · 실행 세션 ").append(fmt(last28.activity().appOpenSessions()))
                .append(" · 첫 기록 사용자 ").append(fmt(last28.firstLogCreateUsers()))
                .append(" · 기록 사용자 ").append(fmt(last28.logCreateUsers()))
                .append(" · 신규 기록(DB) ").append(fmt(last28.dbLogCreateCount()))
                .append(" · 로그인·연결 ").append(fmt(last28.loginUsers())).append('\n');
        message.append("• 2개월 연속 기록자 ").append(fmt(report.consecutiveTwoMonthRecorders())).append("명 (")
                .append(report.anchorMonth().minusMonths(1)).append(" · ").append(report.anchorMonth()).append(" 완료월)\n");
        signals(message, "출시 관찰 · 완료 14일", report.last14Signals());
        signals(message, "출시 관찰 · 완료 28일", report.last28Signals());
        return message.toString();
    }

    private static void traffic(StringBuilder message, DailyReportDto report) {
        var cf = report.cloudflare();
        heading(message, "트래픽 · Cloudflare");
        if (cf.error() == null) {
            message.append("• 요청 ").append(fmt(cf.requests())).append(" · 방문 ").append(fmt(cf.visits()))
                    .append(" · 페이지뷰 ").append(fmt(cf.pageViews())).append('\n');
        } else {
            message.append("• Cloudflare 집계를 가져오지 못했어요.\n");
        }
        var ga4 = report.ga4();
        heading(message, "사용자 · GA4 잠정치");
        if (ga4.error() == null) {
            message.append("• 세션 ").append(fmt(ga4.sessions())).append(" · 활성 ").append(fmt(ga4.activeUsers()))
                    .append(" · 페이지뷰 ").append(fmt(ga4.pageViews())).append(" · 신규 ").append(fmt(ga4.newUsers()))
                    .append('\n');
            message.append("• 선택일 값은 잠정치이며 이후 보정될 수 있어요.\n");
        } else {
            message.append("• GA4 KST 집계를 가져오지 못했어요.\n");
        }
    }

    private static void current(StringBuilder message, DailyReportDto report) {
        var current = report.currentStatus();
        heading(message, "운영 상태 · " + current.asOf().format(KST_TIME) + " 현재");
        message.append("• 미답변 문의 ").append(fmt(current.openFeedbackCount())).append("건");
        if (current.openFeedbackOver24hCount() > 0) {
            message.append(" · ⚠️ 24시간 이상 ").append(fmt(current.openFeedbackOver24hCount())).append("건");
        }
        message.append('\n');
        var pods = report.kubernetes().pods();
        if (report.kubernetes().error() != null) {
            message.append("• K8s 상태를 가져오지 못했어요.\n");
            return;
        }
        var issues = pods.stream().filter(pod -> !"Succeeded".equals(pod.phase()) && !healthy(pod)).toList();
        if (issues.isEmpty() && pods.stream().anyMatch(BriefingMessage::healthy)) {
            message.append("• K8s ✅ 정상");
            if (current.apiVersion().matches("[0-9a-fA-F]{7,64}")) {
                message.append(" [").append(current.apiVersion(), 0, 7).append(']');
            }
            message.append('\n');
            return;
        }
        message.append("• K8s ⚠️ 준비 상태 확인이 필요해요.\n");
        for (var pod : issues.stream().limit(5).toList()) {
            message.append("  · ").append(HtmlUtils.htmlEscape(Objects.toString(pod.name(), "이름 미확인"))).append(" · ")
                    .append(HtmlUtils.htmlEscape(Objects.toString(pod.phase(), "상태 미확인"))).append('\n');
        }
        if (issues.size() > 5) message.append("  · 그 외 ").append(issues.size() - 5).append("개\n");
    }

    private static boolean healthy(DailyReportDto.PodStatusDto pod) {
        return "Running".equals(pod.phase()) && pod.ready();
    }

    private static void platforms(StringBuilder message, List<AdminPlatformSummaryDto> platforms, long total, boolean shares) {
        heading(message, "기기 플랫폼 · 실행 세션 / 이벤트");
        for (var platform : platforms) {
            message.append("• ").append(PLATFORMS.get(platform.platform())).append(' ')
                    .append(fmt(platform.appOpenSessions())).append(" / ").append(fmt(platform.events()));
            if (shares && total > 0) {
                var share = BigDecimal.valueOf(platform.appOpenSessions()).movePointRight(2)
                        .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
                message.append(" · ").append(share.toPlainString()).append('%');
            }
            message.append('\n');
        }
    }

    private static void ai(StringBuilder message, Map<String, Metric> metrics) {
        heading(message, "외부 AI 활동");
        message.append("• 최초 승인 ").append(metric(metrics.get("oauthAccounts")))
                .append(" · 위젯 귀환 ").append(metric(metrics.get("returnSessions")))
                .append(" · 프롬프트 복사 ").append(metric(metrics.get("promptCopies"))).append('\n');
        message.append("• MCP 성공 조회 ").append(metric(metrics.get("mcpReadAccounts")))
                .append(" · 7일 이후 재조회 ").append(metric(metrics.get("mcpReturnAfter7DaysAccounts"))).append('\n');
    }

    private static void signals(StringBuilder message, String label, List<Card> cards) {
        heading(message, label + " · 달력 고정 28일");
        var summary = new StringJoiner(" · ");
        for (var signal : SIGNALS) {
            var card = cards.stream().filter(item -> item.key().equals(signal.card())).findFirst().orElseThrow();
            summary.add(signal.label() + " " + metric(card.metrics().get(signal.metric())));
        }
        message.append("• ").append(summary).append('\n');
    }

    private static String metric(Metric metric) {
        if (metric.value() == null) return "미측정";
        var count = fmt(metric.value().longValue());
        return "partial_window".equals(metric.availability()) ? count + " (부분 수집)" : count;
    }

    private static void versus(StringBuilder message, String name, long current, BigDecimal baseline) {
        var change = BigDecimal.valueOf(current).subtract(baseline);
        message.append("• ").append(name).append(' ').append(fmt(current)).append(" · 기준 ")
                .append(baseline.toPlainString()).append(" · ");
        if (change.signum() > 0) message.append('+');
        message.append(change.toPlainString()).append('\n');
    }

    private static void heading(StringBuilder message, String title) {
        message.append("\n<b>").append(title).append("</b>\n");
    }

    private static String fmt(long value) {
        return NumberFormat.getNumberInstance(Locale.KOREA).format(value);
    }

    private record Signal(String card, String label, String metric) {}
}
