package com.watchlog.api.service;

import com.watchlog.api.domain.FeedbackAuthorRole;
import com.watchlog.api.domain.FeedbackCategory;
import com.watchlog.api.domain.FeedbackEnvironment;
import com.watchlog.api.domain.FeedbackMessageEntity;
import com.watchlog.api.domain.FeedbackStatus;
import com.watchlog.api.domain.FeedbackThreadEntity;
import com.watchlog.api.dto.CreateFeedbackThreadRequest;
import com.watchlog.api.dto.FeedbackMessageDto;
import com.watchlog.api.dto.FeedbackThreadDetailDto;
import com.watchlog.api.dto.FeedbackThreadPageDto;
import com.watchlog.api.dto.FeedbackThreadSummaryDto;
import com.watchlog.api.repo.FeedbackMessageRepository;
import com.watchlog.api.repo.FeedbackThreadRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static com.watchlog.api.domain.FeedbackStatus.*;

@Service
public class FeedbackService {

    private final FeedbackThreadRepository feedbackThreadRepository;
    private final FeedbackMessageRepository feedbackMessageRepository;
    private final AccountWriteLock accountWriteLock;
    private final ApplicationEventPublisher events;
    private final String adminFeedbackToken;

    public FeedbackService(
            FeedbackThreadRepository feedbackThreadRepository,
            FeedbackMessageRepository feedbackMessageRepository,
            AccountWriteLock accountWriteLock,
            ApplicationEventPublisher events,
            @Value("${admin.feedback.token:${admin.analytics.token:}}") String adminFeedbackToken
    ) {
        this.feedbackThreadRepository = feedbackThreadRepository;
        this.feedbackMessageRepository = feedbackMessageRepository;
        this.accountWriteLock = accountWriteLock;
        this.events = events;
        this.adminFeedbackToken = adminFeedbackToken;
    }

    @Transactional
    public FeedbackThreadDetailDto createThread(UUID userId, CreateFeedbackThreadRequest request) {
        requireUser(userId);
        if (request.category() == null) {
            throw new IllegalArgumentException("category is required");
        }
        String body = normalizeBody(request.body());
        String subject = normalizeSubject(request.subject());
        UUID clientThreadId = request.clientThreadId();
        accountWriteLock.acquire(userId);
        if (clientThreadId != null) {
            var existing = feedbackThreadRepository.findIdByClientThreadId(userId, clientThreadId);
            if (existing.isPresent()) {
                var thread = lockOwnedThread(userId, existing.get());
                var messages = messages(thread);
                if (thread.getCategory() != request.category() || !Objects.equals(thread.getSubject(), subject)
                        || messages.isEmpty() || !messages.getFirst().getBody().equals(body)) {
                    throw conflict("feedback_idempotency_mismatch");
                }
                return toDetail(thread, messages);
            }
        }

        var environment = FeedbackEnvironment.from(request.clientPlatform(), request.appVersion(),
                request.osFamily(), request.locale());
        var thread = feedbackThreadRepository.save(new FeedbackThreadEntity(UUID.randomUUID(), userId,
                request.category(), subject, clientThreadId, environment));
        var message = append(thread, List.of(), FeedbackAuthorRole.USER, body, null, OPEN);
        notifyUserMessage(thread, message, false);
        return toDetail(thread, List.of(message));
    }

    @Transactional(readOnly = true)
    public List<FeedbackThreadSummaryDto> listOwnThreads(UUID userId) {
        requireUser(userId);
        return feedbackThreadRepository.findByUserIdOrderByUpdatedAtDesc(userId).stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public FeedbackThreadDetailDto getOwnThread(UUID userId, UUID threadId) {
        requireUser(userId);
        var thread = feedbackThreadRepository.findByIdAndUserId(threadId, userId)
                .orElseThrow(FeedbackService::notFound);
        return toDetail(thread);
    }

    @Transactional
    public FeedbackThreadDetailDto addUserMessage(UUID userId, UUID threadId, UUID clientMessageId, String body) {
        requireUser(userId);
        var thread = lockOwnedThread(userId, threadId);
        if (clientMessageId == null) {
            throw new IllegalArgumentException("clientMessageId is required");
        }
        String normalized = normalizeBody(body);
        var existing = feedbackMessageRepository.findByThread_IdAndClientMessageId(threadId, clientMessageId);
        if (existing.isPresent()) {
            if (!existing.get().getBody().equals(normalized)) {
                throw conflict("feedback_idempotency_mismatch");
            }
            return toDetail(thread);
        }
        if (thread.getStatus() == CLOSED) {
            throw conflict("feedback_thread_closed");
        }
        var message = append(thread, messages(thread), FeedbackAuthorRole.USER, normalized, clientMessageId, OPEN);
        notifyUserMessage(thread, message, true);
        return toDetail(thread);
    }

    @Transactional(readOnly = true)
    public List<FeedbackThreadSummaryDto> listAdminThreads(String token, int limit) {
        verifyAdminToken(token);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return feedbackThreadRepository.findAllByOrderByUpdatedAtDesc(PageRequest.of(0, safeLimit)).stream()
                .map(this::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public FeedbackThreadDetailDto getAdminThread(String token, UUID threadId) {
        verifyAdminToken(token);
        return toDetail(feedbackThreadRepository.findById(threadId).orElseThrow(FeedbackService::notFound));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public FeedbackThreadPageDto pageAdminThreads(String token, String status, FeedbackCategory category,
                                                  String query, String cursor, int limit) {
        verifyAdminToken(token);
        if (!"ALL".equals(status)) {
            FeedbackStatus.valueOf(status);
        }
        String search = query == null ? "" : query.strip();
        if (search.length() > 120) {
            throw new IllegalArgumentException("q must be 120 characters or fewer");
        }
        String categoryName = category == null ? "" : category.name();
        int size = Math.clamp(limit, 1, 200);
        var boundary = Cursor.decode(cursor);
        var matching = feedbackThreadRepository.findPage(status, categoryName, search, boundary.time(),
                boundary.id(), size + 1);
        var page = matching.subList(0, Math.min(size, matching.size()));
        var counts = feedbackThreadRepository.countBySearch(categoryName, search);
        return new FeedbackThreadPageDto(page.stream().map(this::toSummary).toList(),
                new FeedbackThreadPageDto.Counts(counts.getAllCount(), counts.getOpenCount(),
                        counts.getAnsweredCount(), counts.getClosedCount()),
                matching.size() > size ? Cursor.from(page.getLast()).encode() : null);
    }

    @Transactional
    public FeedbackThreadDetailDto replyAsAdmin(String token, UUID threadId, String body, boolean closeAfterReply,
                                               UUID lastKnownMessageId) {
        verifyAdminToken(token);
        var thread = lockThread(threadId);
        var messages = messages(thread);
        if (closeAfterReply) {
            ensureNoNewUserMessage(messages, lastKnownMessageId);
        }
        append(thread, messages, FeedbackAuthorRole.ADMIN, normalizeBody(body), null,
                closeAfterReply ? CLOSED : ANSWERED);
        return toDetail(thread);
    }

    @Transactional
    public FeedbackThreadDetailDto setStatus(String token, UUID threadId, FeedbackStatus status,
                                            UUID lastKnownMessageId) {
        verifyAdminToken(token);
        if (status != OPEN && status != CLOSED) {
            throw new IllegalArgumentException("status must be OPEN or CLOSED");
        }
        var thread = lockThread(threadId);
        var messages = messages(thread);
        if (status == CLOSED) {
            ensureNoNewUserMessage(messages, lastKnownMessageId);
        }
        if (thread.getStatus() != status) {
            thread.updateStatus(status, nextTimestamp(thread, messages));
        }
        return toDetail(thread, messages);
    }

    private void ensureNoNewUserMessage(List<FeedbackMessageEntity> messages, UUID lastKnownMessageId) {
        if (lastKnownMessageId == null) {
            return;
        }
        for (var message : messages.reversed()) {
            if (message.getId().equals(lastKnownMessageId)) {
                return;
            }
            if (message.getAuthorRole() == FeedbackAuthorRole.USER) {
                throw conflict("feedback_new_message_arrived");
            }
        }
        throw conflict("feedback_new_message_arrived");
    }

    private FeedbackMessageEntity append(FeedbackThreadEntity thread, List<FeedbackMessageEntity> messages,
                                         FeedbackAuthorRole role, String body, UUID clientMessageId,
                                         FeedbackStatus status) {
        var at = nextTimestamp(thread, messages);
        thread.updateStatus(status, at);
        return feedbackMessageRepository.save(new FeedbackMessageEntity(UUID.randomUUID(), thread,
                role, body, clientMessageId, at));
    }

    private static OffsetDateTime nextTimestamp(FeedbackThreadEntity thread, List<FeedbackMessageEntity> messages) {
        var previous = thread.getUpdatedAt();
        if (!messages.isEmpty() && messages.getLast().getCreatedAt().isAfter(previous)) {
            previous = messages.getLast().getCreatedAt();
        }
        // Keep message order stable across requests even if two clocks tick in the same database microsecond.
        var earliest = previous.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS)
                .plus(1, ChronoUnit.MICROS);
        var now = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.MICROS);
        return now.isAfter(earliest) ? now : earliest;
    }

    private void notifyUserMessage(FeedbackThreadEntity thread, FeedbackMessageEntity message, boolean followUp) {
        events.publishEvent(new FeedbackTelegramNotifier.Notice(thread.getId(), thread.getCategory(),
                thread.getEnvironment(), message.getCreatedAt(), feedbackThreadRepository.countByStatus(OPEN), followUp));
    }

    private FeedbackThreadSummaryDto toSummary(FeedbackThreadEntity thread) {
        var messages = messages(thread);
        FeedbackMessageEntity lastMessage = messages.isEmpty() ? null : messages.get(messages.size() - 1);
        return FeedbackThreadSummaryDto.from(thread, messages.size(), lastMessage);
    }

    private FeedbackThreadDetailDto toDetail(FeedbackThreadEntity thread) {
        return toDetail(thread, messages(thread));
    }

    private FeedbackThreadDetailDto toDetail(FeedbackThreadEntity thread, List<FeedbackMessageEntity> messages) {
        return FeedbackThreadDetailDto.from(thread, messages.stream().map(FeedbackMessageDto::from).toList());
    }

    private List<FeedbackMessageEntity> messages(FeedbackThreadEntity thread) {
        return feedbackMessageRepository.findByThread_IdOrderByCreatedAtAscIdAsc(thread.getId());
    }

    private FeedbackThreadEntity lockThread(UUID id) {
        return feedbackThreadRepository.findForUpdate(id).orElseThrow(FeedbackService::notFound);
    }

    private FeedbackThreadEntity lockOwnedThread(UUID userId, UUID id) {
        return feedbackThreadRepository.findOwnedForUpdate(id, userId).orElseThrow(FeedbackService::notFound);
    }

    private static FeedbackProblem notFound() {
        return new FeedbackProblem(HttpStatus.NOT_FOUND, "feedback_thread_not_found");
    }

    private static FeedbackProblem conflict(String code) {
        return new FeedbackProblem(HttpStatus.CONFLICT, code);
    }

    private void requireUser(UUID userId) {
        if (userId == null) {
            throw new IllegalArgumentException("X-User-Id header is required");
        }
    }

    private void verifyAdminToken(String token) {
        if (adminFeedbackToken == null || adminFeedbackToken.isBlank()) {
            throw new FeedbackProblem(HttpStatus.FORBIDDEN, "feedback_admin_unavailable");
        }
        if (token == null || !MessageDigest.isEqual(adminFeedbackToken.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8))) {
            throw new FeedbackProblem(HttpStatus.UNAUTHORIZED, "feedback_admin_authentication_required");
        }
    }

    private String normalizeBody(String body) {
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("body is required");
        }
        String trimmed = body.trim();
        if (trimmed.length() > 4000) {
            throw new IllegalArgumentException("body must be 4000 characters or fewer");
        }
        return trimmed;
    }

    private String normalizeSubject(String subject) {
        if (subject == null || subject.isBlank()) return null;
        String trimmed = subject.trim();
        if (trimmed.length() > 120) {
            throw new IllegalArgumentException("subject must be 120 characters or fewer");
        }
        return trimmed;
    }

    private record Cursor(OffsetDateTime time, UUID id) {
        static Cursor from(FeedbackThreadEntity thread) {
            return new Cursor(thread.getUpdatedAt(), thread.getId());
        }

        String encode() {
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString((time + "/" + id).getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String value) {
            if (value == null || value.isBlank()) {
                return new Cursor(null, null);
            }
            try {
                if (value.length() <= 128) {
                    var fields = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8).split("/", -1);
                    if (fields.length == 2) {
                        return new Cursor(OffsetDateTime.parse(fields[0]), UUID.fromString(fields[1]));
                    }
                }
            } catch (IllegalArgumentException | java.time.DateTimeException ignored) {
                // The outward error only describes the cursor format.
            }
            throw new FeedbackProblem(HttpStatus.BAD_REQUEST, "invalid_feedback_cursor");
        }
    }
}
