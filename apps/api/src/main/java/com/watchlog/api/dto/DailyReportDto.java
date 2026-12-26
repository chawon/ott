package com.watchlog.api.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record DailyReportDto(
        String date,
        OffsetDateTime generatedAt,
        CloudflareStatsDto cloudflare,
        Ga4StatsDto ga4,
        InternalStatsDto internal,
        K8sStatusDto kubernetes,
        Window window,
        Previous7Days previous7Days,
        List<AdminPlatformSummaryDto> resolvedPlatforms,
        Map<String, AdminLaunchAnalyticsDto.Metric> aiActivity,
        FeedbackOnDate feedback,
        CurrentStatus currentStatus,
        ReportDeliveryDto.Snapshot delivery
) {
    public record Window(OffsetDateTime from, OffsetDateTime to) {}

    public record Previous7Days(OffsetDateTime from, OffsetDateTime to, Average average) {}

    public record Average(BigDecimal qualifiedActors, BigDecimal appOpenSessions, BigDecimal firstLogCreateUsers,
                          BigDecimal logCreateUsers, BigDecimal dbLogCreateCount, BigDecimal loginUsers) {}

    public record FeedbackOnDate(long createdOnDateCount) {}

    public record CurrentStatus(OffsetDateTime asOf, long openFeedbackCount, long openFeedbackOver24hCount, String apiVersion) {}

    public record CloudflareStatsDto(
            long requests,
            long visits,
            long uniqueVisitors,
            long pageViews,
            String error
    ) {
        public CloudflareStatsDto(long requests, long visits, long pageViews, String error) {
            this(requests, visits, visits, pageViews, error);
        }
    }

    public record Ga4StatsDto(
            long sessions,
            long activeUsers,
            long pageViews,
            long newUsers,
            String error
    ) {}

    public record InternalStatsDto(
            long dau,
            long titleSearchUsers,
            long titleSelectUsers,
            long loginUsers,
            long firstLogCreateUsers,
            long logCreateUsers,
            long dbLogCreateCount,
            AdminActivityWindowDto activity,
            AdminReachSummaryDto reach
    ) {}

    public record K8sStatusDto(
            List<PodStatusDto> pods,
            String error
    ) {}

    public record PodStatusDto(
            String name,
            String phase,
            String imageTag,
            String cpuUsage,
            String memoryUsage,
            boolean ready
    ) {}
}
