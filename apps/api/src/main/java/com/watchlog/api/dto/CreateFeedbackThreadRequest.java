package com.watchlog.api.dto;

import com.watchlog.api.domain.FeedbackCategory;

import java.util.UUID;

public record CreateFeedbackThreadRequest(
        FeedbackCategory category,
        String subject,
        String body,
        UUID clientThreadId,
        String clientPlatform,
        String appVersion,
        String osFamily,
        String locale
) {
}
