package com.watchlog.api.repo;

import com.watchlog.api.domain.WatchLogHistoryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
