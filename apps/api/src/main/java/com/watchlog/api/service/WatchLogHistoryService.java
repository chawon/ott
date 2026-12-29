package com.watchlog.api.service;

import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.domain.WatchLogHistoryEntity;
import com.watchlog.api.repo.WatchLogHistoryRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class WatchLogHistoryService {

    private final WatchLogHistoryRepository repo;

    public WatchLogHistoryService(WatchLogHistoryRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public void recordSnapshot(WatchLogEntity log) {
        saveSnapshot(log, log, OffsetDateTime.now());
    }

    @Transactional
    public void mergeHistory(WatchLogEntity source, WatchLogEntity target) {
        boolean missingSource = !repo.hasCurrentSnapshot(source.getId());
        boolean missingTarget = !repo.hasCurrentSnapshot(target.getId());
        repo.moveToRecord(source.getId(), target.getId());
        if (missingSource) saveCurrentVersion(source, target);
        if (missingTarget) saveCurrentVersion(target, target);
    }

    private void saveCurrentVersion(WatchLogEntity log, WatchLogEntity representative) {
        var versionTime = log.getUpdatedAt() == null ? log.getCreatedAt() : log.getUpdatedAt();
        saveSnapshot(log, representative, versionTime);
    }

    private void saveSnapshot(WatchLogEntity log, WatchLogEntity representative, OffsetDateTime recordedAt) {
        var h = new WatchLogHistoryEntity(UUID.randomUUID(), representative);
        h.setRecordedAt(recordedAt);
        h.setStatus(log.getStatus());
        h.setRating(log.getRating());
        h.setNote(log.getNote());
        h.setSpoiler(log.isSpoiler());
        h.setOtt(log.getOtt());
        h.setWatchedAt(log.getWatchedAt());
        h.setSeasonNumber(log.getSeasonNumber());
        h.setEpisodeNumber(log.getEpisodeNumber());
        h.setSeasonPosterUrl(log.getSeasonPosterUrl());
        h.setSeasonYear(log.getSeasonYear());
        h.setOrigin(log.getOrigin());
        h.setPlace(log.getPlace());
        h.setOccasion(log.getOccasion());
        repo.save(h);
    }

    @Transactional(readOnly = true)
    public List<WatchLogHistoryEntity> list(UUID logId, UUID userId, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return repo.findForOwner(logId, userId, PageRequest.of(0, safeLimit));
    }
}
