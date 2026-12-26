package com.watchlog.api.dto;

import java.util.List;

public record FeedbackThreadPageDto(List<FeedbackThreadSummaryDto> items, Counts counts, String nextCursor) {
    public record Counts(long all, long open, long answered, long closed) {}
}
