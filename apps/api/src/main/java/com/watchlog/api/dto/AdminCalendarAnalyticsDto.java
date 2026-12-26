package com.watchlog.api.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record AdminCalendarAnalyticsDto(
        OffsetDateTime from,
        OffsetDateTime to,
        long calendarEntryActors,
        long calendarOpenActors,
        long calendarMonthChangeActors,
        long calendarDaySelectActors,
        long recallEligibleActors,
        long recallIneligibleActors,
        long recallUnknownActors,
        long recallImpressionActors,
        long recallDetailOpenActors,
        List<AdminLaunchAnalyticsDto.Breakdown> nativePlatforms
) {
    public AdminCalendarAnalyticsDto(OffsetDateTime from, OffsetDateTime to, long calendarEntryActors,
                                     long calendarOpenActors, long calendarMonthChangeActors, long calendarDaySelectActors,
                                     long recallEligibleActors, long recallIneligibleActors, long recallUnknownActors,
                                     long recallImpressionActors, long recallDetailOpenActors) {
        this(from, to, calendarEntryActors, calendarOpenActors, calendarMonthChangeActors, calendarDaySelectActors,
                recallEligibleActors, recallIneligibleActors, recallUnknownActors, recallImpressionActors,
                recallDetailOpenActors, List.of());
    }
}
