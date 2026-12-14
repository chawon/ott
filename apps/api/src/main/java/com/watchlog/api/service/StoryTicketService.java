package com.watchlog.api.service;

import com.watchlog.api.domain.FeelingRating;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.dto.IssueStoryTicketRequest;
import com.watchlog.api.dto.StoryTicketDto;
import com.watchlog.api.repo.StoryTicketRepository;
import com.watchlog.api.repo.StoryTicketRepository.OwnedTicket;
import com.watchlog.api.repo.StoryTicketRepository.StoredTicket;
import com.watchlog.api.repo.UserRepository;
import com.watchlog.api.repo.WatchLogRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class StoryTicketService {
    private static final int ISSUES_PER_MINUTE = 10;
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StoryTicketRepository tickets;
    private final WatchLogRepository logs;
    private final UserRepository users;
    private final AuthService auth;
    private final AccountWriteLock writeLock;

    public StoryTicketService(StoryTicketRepository tickets, WatchLogRepository logs, UserRepository users,
                              AuthService auth, AccountWriteLock writeLock) {
        this.tickets = tickets;
        this.logs = logs;
        this.users = users;
        this.auth = auth;
        this.writeLock = writeLock;
    }

    @Transactional
    public IssueResult issue(UUID ownerId, UUID deviceId, String idempotencyKey, IssueStoryTicketRequest request) {
        writeLock.acquire(ownerId);
        auth.requireActiveDevice(ownerId, deviceId);
        UUID requestKey = parseRequestKey(idempotencyKey);
        var options = IssueStoryTicketRequest.Options.resolve(request.options());
        var sourceRevision = DatabaseTime.rounded(request.sourceUpdatedAt());
        var previous = tickets.findByRequest(ownerId, requestKey);
        if (previous.isPresent()) {
            var stored = previous.get();
            if (!stored.sourceLogId().equals(request.logId()) || !stored.sourceUpdatedAt().isEqual(sourceRevision)
                    || stored.disclosureFlags() != options.disclosureFlags()) {
                throw failure(HttpStatus.CONFLICT, "idempotency_conflict");
            }
            return new IssueResult(new IssuedTicket(stored.code(), openSnapshot(stored)), false);
        }

        var log = logs.findByIdAndUserIdAndDeletedAtIsNull(request.logId(), ownerId)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "record_unavailable"));
        if (log.getStatus() != Status.DONE && log.getStatus() != Status.IN_PROGRESS) {
            throw failure(HttpStatus.CONFLICT, "record_not_shareable");
        }
        if (!log.getUpdatedAt().isEqual(sourceRevision)) throw failure(HttpStatus.CONFLICT, "record_changed");

        var now = DatabaseTime.rounded(OffsetDateTime.now(ZoneOffset.UTC));
        if (tickets.countIssuedSince(ownerId, now.minusMinutes(1)) >= ISSUES_PER_MINUTE) {
            throw failure(HttpStatus.TOO_MANY_REQUESTS, "issue_rate_limited");
        }

        String code = newCode();
        var snapshot = snapshot(log, ownerId, options);
        tickets.insert(ownerId, requestKey,
                new StoredTicket(code, log.getId(), sourceRevision, options.disclosureFlags(), snapshot), now);
        return new IssueResult(new IssuedTicket(code, snapshot), true);
    }

    @Transactional(readOnly = true)
    public StoryTicketDto read(String code) {
        if (!validCode(code)) throw failure(HttpStatus.NOT_FOUND, "ticket_unavailable");
        return openSnapshot(tickets.findByCode(code)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "ticket_unavailable")));
    }

    public StoryTicketDto.Preview preview(StoryTicketDto ticket) {
        var title = ticket.title();
        return new StoryTicketDto.Preview(
                new StoryTicketDto.PreviewTitle(title.name(), title.type(), title.year(), title.posterUrl()),
                ticket.status(), StoryTicketCatalog.previewPlatform(title.type(), ticket.ott())
        );
    }

    @Transactional
    public void close(UUID ownerId, UUID deviceId, String code) {
        writeLock.acquire(ownerId);
        auth.requireActiveDevice(ownerId, deviceId);
        if (!validCode(code) || !tickets.close(ownerId, code, OffsetDateTime.now(ZoneOffset.UTC))) {
            throw failure(HttpStatus.NOT_FOUND, "ticket_unavailable");
        }
    }

    @Transactional(readOnly = true)
    public OwnedPage listOpen(UUID ownerId, UUID deviceId, UUID logId, String cursor, int limit) {
        auth.requireActiveDevice(ownerId, deviceId);
        if (limit < 1 || limit > 100 || cursor != null && !validCode(cursor)) {
            throw failure(HttpStatus.BAD_REQUEST, "invalid_request");
        }
        var result = tickets.listOpen(ownerId, logId, cursor, limit + 1);
        if (result.size() <= limit) return new OwnedPage(result, null);
        return new OwnedPage(result.subList(0, limit), result.get(limit - 1).code());
    }

    private StoryTicketDto snapshot(WatchLogEntity log, UUID ownerId, IssueStoryTicketRequest.Options options) {
        var title = StoryTicketCatalog.snapshotTitle(log.getTitle());
        boolean series = title.type() == TitleType.series;
        var profile = options.includeProfile() ? users.findById(ownerId).orElseThrow() : null;
        return new StoryTicketDto(
                title, log.getStatus(), log.getWatchedAt().atZoneSameInstant(SEOUL).toLocalDate(),
                StringUtils.hasText(log.getOtt()) ? log.getOtt() : null,
                series ? log.getSeasonNumber() : null, series ? log.getEpisodeNumber() : null,
                options.includeRating() ? FeelingRating.displayBucket(log.getRating()) : null,
                options.includeNote() && StringUtils.hasText(log.getNote()) ? log.getNote() : null,
                profile == null ? null : profile.getNickname(),
                profile == null ? null : profile.getPersonaKey(),
                options.includePlace() ? log.getPlace() : null,
                options.includeOccasion() ? log.getOccasion() : null
        );
    }

    private static StoryTicketDto openSnapshot(StoredTicket ticket) {
        if (ticket.snapshot() == null) throw failure(HttpStatus.GONE, "ticket_unavailable");
        return ticket.snapshot();
    }

    private static UUID parseRequestKey(String value) {
        if (value != null && value.length() == 36) {
            try {
                return UUID.fromString(value);
            } catch (IllegalArgumentException invalidUuid) {
                throw failure(HttpStatus.BAD_REQUEST, "invalid_request");
            }
        }
        throw failure(HttpStatus.BAD_REQUEST, "invalid_request");
    }

    private static String newCode() {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static boolean validCode(String code) {
        return CODE.matcher(code).matches();
    }

    private static ResponseStatusException failure(HttpStatus status, String error) {
        return new ResponseStatusException(status, error);
    }

    public record IssuedTicket(String code, StoryTicketDto ticket) {}

    public record IssueResult(IssuedTicket issued, boolean created) {}

    public record OwnedPage(List<OwnedTicket> items, String nextCursor) {}
}
