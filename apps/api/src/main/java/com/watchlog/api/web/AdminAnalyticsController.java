package com.watchlog.api.web;

import com.watchlog.api.dto.AdminAnalyticsOverviewDto;
import com.watchlog.api.dto.AdminAcquisitionAnalyticsDto;
import com.watchlog.api.dto.AdminCalendarAnalyticsDto;
import com.watchlog.api.dto.AdminCuratedAnalyticsDto;
import com.watchlog.api.dto.AdminEventRowDto;
import com.watchlog.api.dto.AdminLaunchAnalyticsDto;
import com.watchlog.api.dto.AdminMigrationStatusDto;
import com.watchlog.api.dto.AdminRetentionDto;
import com.watchlog.api.service.AdminAnalyticsRequestException;
import com.watchlog.api.service.AnalyticsService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/internal/admin/analytics")
public class AdminAnalyticsController {

    private final AnalyticsService analyticsService;

    public AdminAnalyticsController(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    @GetMapping("/overview")
    public AdminAnalyticsOverviewDto overview(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "days", defaultValue = "30") int days,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        return analyticsService.adminOverview(token, days, end);
    }

    @GetMapping("/acquisition")
    public AdminAcquisitionAnalyticsDto acquisition(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "days", defaultValue = "30") int days,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        return analyticsService.adminAcquisition(token, days, end);
    }

    @GetMapping("/launches")
    public AdminLaunchAnalyticsDto launches(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(defaultValue = "14") int days,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        return analyticsService.adminLaunches(token, days, end);
    }

    @GetMapping("/curated")
    public AdminCuratedAnalyticsDto curated(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "days", defaultValue = "30") int days
    ) {
        return analyticsService.adminCuratedAnalytics(token, days);
    }

    @GetMapping("/retention")
    public AdminRetentionDto retention(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) String days,
            @RequestParam(required = false) String end,
            @RequestParam(required = false) String scope,
            HttpServletResponse response
    ) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return analyticsService.adminRetention(token, days, end, scope);
    }

    @GetMapping("/calendar")
    public AdminCalendarAnalyticsDto calendar(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "end", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end,
            @RequestParam(value = "platform", required = false) String platform
    ) {
        return analyticsService.adminCalendarAnalytics(token, end, platform);
    }

    @GetMapping("/events")
    public List<AdminEventRowDto> events(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "days", defaultValue = "30") int days,
            @RequestParam(value = "limit", defaultValue = "200") int limit,
            @RequestParam(value = "eventName", required = false) String eventName,
            @RequestParam(value = "platform", required = false) String platform,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end
    ) {
        return analyticsService.adminRecentEvents(token, days, limit, eventName, platform, end);
    }

    @GetMapping("/migration-status")
    public AdminMigrationStatusDto migrationStatus(
            @RequestHeader(value = "X-Admin-Token", required = false) String token
    ) {
        return analyticsService.adminMigrationStatus(token);
    }

    @ExceptionHandler(AdminAnalyticsRequestException.class)
    ResponseEntity<Map<String, String>> invalidWindow(AdminAnalyticsRequestException error) {
        return ResponseEntity.badRequest().body(Map.of("code", error.getMessage()));
    }
}
