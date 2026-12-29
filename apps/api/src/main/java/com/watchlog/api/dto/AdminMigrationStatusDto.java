package com.watchlog.api.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

public record AdminMigrationStatusDto(
        long totalActiveUsers,
        long migratedUsers,
        long notMigratedUsers,
        double migrationRate,
        List<DailyCount> recentMigrations,
        OffsetDateTime generatedAt
) {
    public record DailyCount(LocalDate date, long count) {}
}
