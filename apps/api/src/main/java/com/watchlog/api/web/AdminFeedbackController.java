package com.watchlog.api.web;

import com.watchlog.api.domain.FeedbackCategory;
import com.watchlog.api.domain.FeedbackStatus;
import com.watchlog.api.dto.FeedbackThreadDetailDto;
import com.watchlog.api.dto.FeedbackThreadPageDto;
import com.watchlog.api.dto.FeedbackThreadSummaryDto;
import com.watchlog.api.service.FeedbackService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/internal/admin/feedback")
public class AdminFeedbackController {

    private final FeedbackService feedbackService;

    public AdminFeedbackController(FeedbackService feedbackService) {
        this.feedbackService = feedbackService;
    }

    @GetMapping("/threads")
    public List<FeedbackThreadSummaryDto> list(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(value = "limit", defaultValue = "100") int limit
    ) {
        return feedbackService.listAdminThreads(token, limit);
    }

    @GetMapping("/threads/page")
    public FeedbackThreadPageDto page(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @RequestParam(defaultValue = "ALL") String status,
            @RequestParam(required = false) FeedbackCategory category,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit
    ) {
        return feedbackService.pageAdminThreads(token, status, category, query, cursor, limit);
    }

    @GetMapping("/threads/{id}")
    public FeedbackThreadDetailDto get(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @PathVariable UUID id
    ) {
        return feedbackService.getAdminThread(token, id);
    }

    @PostMapping("/threads/{id}/reply")
    public FeedbackThreadDetailDto reply(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @PathVariable UUID id,
            @RequestBody ReplyRequest request
    ) {
        return feedbackService.replyAsAdmin(token, id, request.body(), Boolean.TRUE.equals(request.closeAfterReply()),
                request.lastKnownMessageId());
    }

    @PatchMapping("/threads/{id}/status")
    public FeedbackThreadDetailDto status(
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @PathVariable UUID id,
            @RequestBody StatusRequest request
    ) {
        return feedbackService.setStatus(token, id, request.status(), request.lastKnownMessageId());
    }

    record ReplyRequest(String body, Boolean closeAfterReply, UUID lastKnownMessageId) {}
    record StatusRequest(FeedbackStatus status, UUID lastKnownMessageId) {}
}
