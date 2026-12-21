package com.watchlog.api.dto;

import java.time.OffsetDateTime;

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
        long recallDetailOpenActors
) {}
