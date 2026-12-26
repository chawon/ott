package com.watchlog.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record AdminLaunchAnalyticsDto(int days, LocalDate end, OffsetDateTime from, OffsetDateTime to,
                                      List<Card> cards) {
    public record Card(String key, int days, OffsetDateTime from, OffsetDateTime to, String availability,
                       LocalDate collectedFrom, String reasonCode, Map<String, Metric> metrics,
                       Map<String, List<Breakdown>> breakdowns) {}

    public record Metric(Number value, String availability, LocalDate collectedFrom, String reasonCode,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Long numerator,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Long denominator) {}

    public record Breakdown(String key, Map<String, String> dimensions, Map<String, Metric> metrics) {}
}
