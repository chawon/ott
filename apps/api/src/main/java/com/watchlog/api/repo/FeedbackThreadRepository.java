package com.watchlog.api.repo;

import com.watchlog.api.domain.FeedbackThreadEntity;
import com.watchlog.api.domain.FeedbackStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FeedbackThreadRepository extends JpaRepository<FeedbackThreadEntity, UUID> {
    String SEARCH_SCOPE = """
            (:category = '' or t.category = :category)
            and (:search = '' or strpos(lower(t.subject), lower(:search)) > 0
              or exists (select 1 from feedback_messages m
                where m.thread_id = t.id and strpos(lower(m.body), lower(:search)) > 0))
            """;

    List<FeedbackThreadEntity> findByUserIdOrderByUpdatedAtDesc(UUID userId);
    List<FeedbackThreadEntity> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    Optional<FeedbackThreadEntity> findByIdAndUserId(UUID id, UUID userId);
    long countByStatus(FeedbackStatus status);

    @Query("select t.id from FeedbackThreadEntity t where t.userId = :userId and t.clientThreadId = :clientThreadId")
    Optional<UUID> findIdByClientThreadId(@Param("userId") UUID userId, @Param("clientThreadId") UUID clientThreadId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from FeedbackThreadEntity t where t.id = :id")
    Optional<FeedbackThreadEntity> findForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from FeedbackThreadEntity t where t.id = :id and t.userId = :userId")
    Optional<FeedbackThreadEntity> findOwnedForUpdate(@Param("id") UUID id, @Param("userId") UUID userId);

    @Query(value = "select t.* from feedback_threads t where " + SEARCH_SCOPE + """
            and (:status = 'ALL' or t.status = :status)
            and (cast(:cursorTime as timestamptz) is null
                or (t.updated_at, t.id) < (cast(:cursorTime as timestamptz), cast(:cursorId as uuid)))
            order by t.updated_at desc, t.id desc
            limit :limit
            """, nativeQuery = true)
    List<FeedbackThreadEntity> findPage(@Param("status") String status, @Param("category") String category,
                                         @Param("search") String search, @Param("cursorTime") OffsetDateTime cursorTime,
                                         @Param("cursorId") UUID cursorId, @Param("limit") int limit);

    @Query(value = """
            select count(*) as allCount, count(*) filter (where t.status = 'OPEN') as openCount,
                count(*) filter (where t.status = 'ANSWERED') as answeredCount,
                count(*) filter (where t.status = 'CLOSED') as closedCount
            from feedback_threads t where
            """ + SEARCH_SCOPE, nativeQuery = true)
    StatusCounts countBySearch(@Param("category") String category, @Param("search") String search);

    interface StatusCounts {
        long getAllCount();
        long getOpenCount();
        long getAnsweredCount();
        long getClosedCount();
    }

    @Modifying
    @Query(value = "delete from feedback_threads where user_id = cast(:userId as uuid)", nativeQuery = true)
    int deleteByUserId(@Param("userId") UUID userId);
}
