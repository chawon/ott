package com.watchlog.api.web;

import com.watchlog.api.dto.DailyReportDto;
import com.watchlog.api.dto.ReportDeliveryDto;
import com.watchlog.api.service.AdminAnalyticsRequestException;
import com.watchlog.api.service.DailyReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/internal/admin/report")
public class AdminDailyReportController {
    private final DailyReportService reportService;

    public AdminDailyReportController(DailyReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/daily")
    public DailyReportDto daily(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) String date,
            HttpServletResponse response
    ) {
        authorize(token, response);
        return reportService.buildReport(date);
    }

    @PostMapping("/daily/send")
    public ReportDeliveryDto sendNow(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String force,
            HttpServletResponse response
    ) {
        authorize(token, response);
        return reportService.sendDaily(date, force);
    }

    @PostMapping("/weekly/send")
    public ReportDeliveryDto sendWeekly(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(required = false) String weekEnd,
            @RequestParam(required = false) String force,
            HttpServletResponse response
    ) {
        authorize(token, response);
        return reportService.sendWeekly(weekEnd, force);
    }

    @ExceptionHandler(AdminAnalyticsRequestException.class)
    public ResponseEntity<Map<String, String>> invalidRequest(AdminAnalyticsRequestException exception) {
        return ResponseEntity.badRequest().body(Map.of("code", exception.getMessage()));
    }

    private void authorize(String token, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        reportService.verifyToken(token);
    }
}
