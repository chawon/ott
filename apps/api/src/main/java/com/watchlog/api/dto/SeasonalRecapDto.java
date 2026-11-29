package com.watchlog.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

public record SeasonalRecapDto(
        String key,
        String startDate,
        String endDate,
        int totalLogs,
        String topType,
        String topPlace,
        String topOccasion,
        double doneRatePct,
        double noteFillPct,
        List<SeasonalRecapPosterDto> posters,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Integer> typeCounts
) {}
