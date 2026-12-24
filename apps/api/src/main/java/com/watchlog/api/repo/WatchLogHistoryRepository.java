package com.watchlog.api.repo;

import com.watchlog.api.domain.WatchLogHistoryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface WatchLogHistoryRepository extends JpaRepository<WatchLogHistoryEntity, UUID> {
    @Query("""
            select h from WatchLogHistoryEntity h join fetch h.log l
            where l.id = :logId and l.userId = :userId and l.deletedAt is null
            order by h.recordedAt desc, h.id desc
            """)
    List<WatchLogHistoryEntity> findForOwner(
            @Param("logId") UUID logId, @Param("userId") UUID userId, Pageable pageable);

    @Query(value = """
            select exists (
                select 1 from watch_log_history h join watch_logs l on l.id = h.log_id
                where l.id = :logId
                  and (h.status, h.rating, h.note, h.spoiler, h.ott, h.watched_at, h.season_number,
                       h.episode_number, h.season_poster_url, h.season_year, h.origin, h.place, h.occasion)
                      is not distinct from
                      (l.status, l.rating, l.note, l.spoiler, l.ott, l.watched_at, l.season_number,
                       l.episode_number, l.season_poster_url, l.season_year, l.origin, l.place, l.occasion)
            )
            """, nativeQuery = true)
    boolean hasCurrentSnapshot(@Param("logId") UUID logId);

    @Modifying(flushAutomatically = true)
    @Query(value = "update watch_log_history set log_id = :targetId where log_id = :sourceId", nativeQuery = true)
    void moveToRecord(@Param("sourceId") UUID sourceId, @Param("targetId") UUID targetId);
}
