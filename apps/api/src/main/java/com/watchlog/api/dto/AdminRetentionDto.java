package com.watchlog.api.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;

public record AdminRetentionDto(
        String locale, OffsetDateTime generatedAt, Window window, Months months, String scope, String comparisonScope,
        List<String> limitations,
        long totalRecordedUsers, long totalActiveRecords, long settled5PlusUsers, BigDecimal medianRecordsPerUser,
        List<UserBucket> depthBuckets, RecordsByStatus recordsByStatus, ConnectionSnapshot connectionSnapshot,
        FirstDayBatch firstDayBatch, PeriodBatch periodBatch, List<MonthlyActivity> monthlySeries, SteadySummary steadySummary,
        List<Cohort> cohortMatrix, List<BatchRetention> batchRetentionComparison, List<CompletionPacing> completionPacing,
        List<GenreMix> genreMixComparison, List<EntryGenre> entryGenreBreakdown
) {
    public record Window(int days, OffsetDateTime from, OffsetDateTime to, LocalDate end) {}

    public record Months(YearMonth anchorCompletedMonth, List<YearMonth> displayedCompletedMonths,
                         List<YearMonth> m1EligibleCohortMonths, PartialMonth partialMonth) {}

    public record PartialMonth(YearMonth month, OffsetDateTime from, OffsetDateTime to) {}

    public record Ratio(Long numerator, long denominator, BigDecimal rate, String availability) {}

    public record UserBucket(String key, long users, Ratio share) {}

    public record RecordsByStatus(long DONE, long IN_PROGRESS, long WISHLIST, long indeterminateStatusRecords) {}

    public record ConnectionSnapshot(OffsetDateTime registeredAt, OffsetDateTime approvalBefore,
                                     Ratio multiRegisteredDeviceUsers, Ratio currentAiRegisteredUsers,
                                     Ratio approvedAiOauthUsers) {}

    public record FirstDayBatch(long cohortNewRecorders, List<UserBucket> buckets, BatchTypeUsers batchTypeUsers) {}

    public record BatchTypeUsers(long withCompleted, long wishlistOnly, long inProgressWithoutDone,
                                 long indeterminateBatchTypeUsers) {}

    public record PeriodBatch(long periodCreateUsers, long periodCreatedRecords, Ratio day3PlusUsers, Ratio day5PlusUsers,
                              Ratio recordsOn3PlusDays) {}

    public record MonthlyActivity(YearMonth month, OffsetDateTime from, OffsetDateTime to, boolean partial,
                                  long createUsers, long progressOnlyUsers, long activeRecorders,
                                  long firstMonthRecorders, long returningRecorders, long completedTransitionUsers) {}

    public record SteadySummary(long consecutive2MonthsUsers, long consecutive3PlusMonthsUsers, long steady2Of3MonthsUsers) {}

    public record Cohort(YearMonth month, long m0Users, Ratio m1, Ratio m2, Ratio m3) {}

    public record BatchRetention(String key, Ratio m1) {}

    public record CompletionPacing(String titleType, long indeterminateInitialHistoryRecords,
                                   CompletionFrom inProgress, CompletionFrom wishlist) {}

    public record CompletionFrom(long startedRecords, long completedRecords, BigDecimal medianDaysToDone, Ratio reach) {}

    public record GenreMix(String key, CurrentHoldings currentHoldings, Ratio priorToLastMonthRetention,
                           Ratio firstMonthToM1Retention) {}

    public record CurrentHoldings(long users, Ratio share, BigDecimal medianRecordsPerUser, BigDecimal averageRecordsPerUser) {}

    public record EntryGenre(String titleType, long users, Ratio share, long expandedToOtherGenreUsers) {}
}
