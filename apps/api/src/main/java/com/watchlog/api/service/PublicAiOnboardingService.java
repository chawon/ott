package com.watchlog.api.service;

import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.domain.WatchLogHistoryEntity;
import com.watchlog.api.dto.AuthRegisterResponse;
import com.watchlog.api.dto.SyncChange;
import com.watchlog.api.dto.SyncLogPayload;
import com.watchlog.api.dto.SyncTitlePayload;
import com.watchlog.api.dto.WatchLogHistoryDto;
import com.watchlog.api.repo.TitleRepository;
import com.watchlog.api.repo.UserRepository;
import com.watchlog.api.repo.WatchLogHistoryRepository;
import com.watchlog.api.repo.WatchLogRepository;
import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class PublicAiOnboardingService {
    private final AuthService auth;
    private final SyncService sync;
    private final TitleRepository titles;
    private final WatchLogRepository logs;
    private final WatchLogHistoryRepository history;
    private final UserRepository users;
    private final AccountWriteLock writeLock;
    private final EntityManager entityManager;
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public PublicAiOnboardingService(AuthService auth, SyncService sync, TitleRepository titles,
                                     WatchLogRepository logs, WatchLogHistoryRepository history, UserRepository users,
                                     AccountWriteLock writeLock, EntityManager entityManager, JdbcClient jdbc,
                                     ObjectMapper json) {
        this.auth = auth;
        this.sync = sync;
        this.titles = titles;
        this.logs = logs;
        this.history = history;
        this.users = users;
        this.writeLock = writeLock;
        this.entityManager = entityManager;
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public long browserRecordCount(UUID userId, UUID deviceId) {
        auth.requireActiveDevice(userId, deviceId);
        return logs.countByUserIdAndDeletedAtIsNull(userId);
    }

    @Transactional
    public AuthRegisterResponse start(String key, String mode, Snapshot snapshot, String userAgent, String language) {
        return start(key, "", mode, snapshot, userAgent, language);
    }

    @Transactional
    public AuthRegisterResponse startForChatGpt(String clientId, String key, String mode, Snapshot snapshot,
                                               String userAgent, String language) {
        return start(key, "chatgpt:" + clientId + ":", mode, snapshot, userAgent, language);
    }

    private AuthRegisterResponse start(String key, String keyNamespace, String mode, Snapshot snapshot,
                                       String userAgent, String language) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{43}")) {
            throw new IllegalArgumentException("Invalid onboarding key");
        }
        if (!("empty".equals(mode) && snapshot == null || "local_sync".equals(mode) && snapshot != null)) {
            throw new IllegalArgumentException("Invalid onboarding mode or snapshot");
        }

        byte[] keyDigest = ChatGptOAuthService.sha256(keyNamespace + key);
        String keyHash = HexFormat.of().formatHex(keyDigest);
        String requestHash = HexFormat.of().formatHex(ChatGptOAuthService.sha256(json.writeValueAsString(
                new SnapshotRequest(mode, snapshot))));
        writeLock.acquire(UUID.nameUUIDFromBytes(keyDigest));
        var previous = jdbc.sql("""
                        select user_id, device_id, request_hash
                        from public_ai_onboardings where key_hash = :hash
                        """).param("hash", keyHash)
                .query((rs, row) -> new Enrollment(rs.getObject("user_id", UUID.class),
                        rs.getObject("device_id", UUID.class), rs.getString("request_hash"))).optional();
        if (previous.isPresent()) {
            var enrollment = previous.get();
            if (!enrollment.requestHash().equals(requestHash)) throw new OnboardingConflict();
            auth.requireActiveDevice(enrollment.userId(), enrollment.deviceId());
            String code = users.findById(enrollment.userId()).orElseThrow(OnboardingConflict::new).getPairingCode();
            return new AuthRegisterResponse(enrollment.userId(), enrollment.deviceId(), code);
        }

        var registered = auth.registerEmpty(userAgent, "web");
        if (snapshot != null) restoreSnapshot(registered.userId(), snapshot, language);
        entityManager.flush();
        jdbc.sql("""
                insert into public_ai_onboardings (key_hash, request_hash, user_id, device_id)
                values (:keyHash, :requestHash, :userId, :deviceId)
                """).param("keyHash", keyHash).param("requestHash", requestHash)
                .param("userId", registered.userId()).param("deviceId", registered.deviceId()).update();
        return registered;
    }

    private void restoreSnapshot(UUID userId, Snapshot snapshot, String language) {
        if (snapshot.titles() == null || snapshot.logs() == null || snapshot.history() == null) {
            throw new IllegalArgumentException("Invalid onboarding snapshot");
        }
        var logIds = new HashSet<UUID>();
        for (var entry : snapshot.logs()) {
            if (entry == null || entry.id() == null || entry.updatedAt() == null || entry.payload() == null
                    || entry.payload().titleId() == null || entry.payload().status() == null
                    || entry.payload().watchedAt() == null || !logIds.add(entry.id())) {
                throw new IllegalArgumentException("Invalid snapshot log");
            }
        }
        var historyIds = new HashSet<UUID>();
        for (var entry : snapshot.history()) {
            if (entry == null || entry.id() == null || !logIds.contains(entry.logId()) || entry.status() == null
                    || entry.recordedAt() == null || entry.watchedAt() == null || !historyIds.add(entry.id())) {
                throw new IllegalArgumentException("Invalid snapshot history");
            }
        }
        if (!logs.findAllById(logIds).isEmpty() || !history.findAllById(historyIds).isEmpty()) {
            throw new OnboardingConflict();
        }
        var canonicalTitles = sync.resolveOnboardingTitles(snapshot.titles(), language);
        var titleIds = snapshot.logs().stream().map(entry -> entry.payload().titleId())
                .map(id -> canonicalTitles.getOrDefault(id, id)).distinct().toList();
        var catalog = new HashMap<UUID, TitleEntity>();
        titles.findAllById(titleIds).forEach(title -> catalog.put(title.getId(), title));

        Map<UUID, WatchLogEntity> imported = new HashMap<>();
        for (SnapshotLog entry : snapshot.logs()) {
            var payload = entry.payload();
            var title = catalog.get(canonicalTitles.getOrDefault(payload.titleId(), payload.titleId()));
            if (title == null) throw new IllegalArgumentException("Missing snapshot title");
            var log = new WatchLogEntity(entry.id(), title, payload.status());
            log.setUserId(userId);
            log.setCreatedAt(entry.createdAt() == null ? entry.updatedAt() : entry.createdAt());
            log.setUpdatedAt(entry.updatedAt());
            log.setDeletedAt(entry.deletedAt());
            log.setWatchedAt(payload.watchedAt());
            log.setRating(decimal(payload.rating()));
            log.setNote(payload.note());
            log.setSpoiler(Boolean.TRUE.equals(payload.spoiler()));
            log.setOtt(payload.ott());
            log.setSeasonNumber(payload.seasonNumber());
            log.setEpisodeNumber(payload.episodeNumber());
            log.setSeasonPosterUrl(payload.seasonPosterUrl());
            log.setSeasonYear(payload.seasonYear());
            if (payload.origin() != null) log.setOrigin(payload.origin());
            log.setPlace(payload.place());
            log.setOccasion(payload.occasion());
            entityManager.persist(log);
            imported.put(log.getId(), log);
        }
        for (var entry : snapshot.history()) {
            var revision = new WatchLogHistoryEntity(entry.id(), imported.get(entry.logId()));
            revision.setRecordedAt(entry.recordedAt());
            revision.setStatus(entry.status());
            revision.setRating(decimal(entry.rating()));
            revision.setNote(entry.note());
            revision.setSpoiler(entry.spoiler());
            revision.setOtt(entry.ott());
            revision.setSeasonNumber(entry.seasonNumber());
            revision.setEpisodeNumber(entry.episodeNumber());
            revision.setSeasonPosterUrl(entry.seasonPosterUrl());
            revision.setSeasonYear(entry.seasonYear());
            revision.setOrigin(entry.origin());
            revision.setWatchedAt(entry.watchedAt());
            revision.setPlace(entry.place());
            revision.setOccasion(entry.occasion());
            entityManager.persist(revision);
        }
    }

    private static BigDecimal decimal(Double value) {
        return value == null ? null : BigDecimal.valueOf(value);
    }

    public record Snapshot(List<SyncChange<SyncTitlePayload>> titles, List<SnapshotLog> logs,
                           List<WatchLogHistoryDto> history) {}

    public record SnapshotLog(UUID id, OffsetDateTime createdAt, OffsetDateTime updatedAt, OffsetDateTime deletedAt,
                              SyncLogPayload payload) {}

    public static final class OnboardingConflict extends RuntimeException {}

    private record SnapshotRequest(String mode, Snapshot snapshot) {}
    private record Enrollment(UUID userId, UUID deviceId, String requestHash) {}
}
