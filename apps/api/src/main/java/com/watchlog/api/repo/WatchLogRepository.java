package com.watchlog.api.repo;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WatchLogRepository extends JpaRepository<WatchLogEntity, UUID> {

    @Query("""
            select w from WatchLogEntity w join fetch w.title t
            where w.userId = :userId and w.deletedAt is null
              and w.watchedAt >= :from and w.watchedAt < :to
              and w.status in :states and t.type in :types
              and (w.watchedAt, w.id) < (:beforeAt, :beforeId)
            order by w.watchedAt desc, w.id desc
            """)
    List<WatchLogEntity> findCalendarPage(@Param("userId") UUID userId,
                                          @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to,
                                          @Param("states") List<Status> states, @Param("types") List<TitleType> types,
                                          @Param("beforeAt") OffsetDateTime beforeAt, @Param("beforeId") UUID beforeId,
                                          Pageable pageable);

    // Load only the selected candidate's title after applying the time window and ranking.
    @Query("""
            select w from WatchLogEntity w
            where w.userId = :userId and w.deletedAt is null and w.status = com.watchlog.api.domain.Status.DONE
              and w.watchedAt >= :from and w.watchedAt < :to
            order by case when function('regexp_like', w.note, '[^[:space:]]') = true
                              or w.place is not null or w.occasion is not null then 0 else 1 end,
                     w.watchedAt desc, w.id desc
            """)
    List<WatchLogEntity> findRecallCandidates(@Param("userId") UUID userId,
                                              @Param("from") OffsetDateTime from, @Param("to") OffsetDateTime to,
                                              Pageable pageable);

    @Query(value = """
            select * from watch_logs w
            where w.deleted_at is null
              and (cast(:userId as uuid) is null or w.user_id = cast(:userId as uuid))
              and (cast(:titleId as uuid) is null or w.title_id = cast(:titleId as uuid))
              and (cast(:status as text) is null or w.status = cast(:status as text))
              and (cast(:origin as text) is null or w.origin = cast(:origin as text))
              and (
                cast(:contentType as text) is null
                or exists (
                  select 1 from titles ct where ct.id = w.title_id and ct.type = cast(:contentType as text)
                )
                or (
                  cast(:contentType as text) = 'video'
                  and exists (select 1 from titles ct where ct.id = w.title_id and ct.type in ('movie', 'series'))
                )
              )
              and (cast(:ott as text) is null or coalesce(w.ott, '') ilike concat('%', cast(:ott as text), '%'))
              and (
                cast(:query as text) is null
                or coalesce(w.note, '') ilike concat('%', cast(:query as text), '%')
                or coalesce(w.ott, '') ilike concat('%', cast(:query as text), '%')
                or exists (
                  select 1 from titles t
                  where t.id = w.title_id
                    and (
                      coalesce(t.name, '') ilike concat('%', cast(:query as text), '%')
                      or coalesce(t.author, '') ilike concat('%', cast(:query as text), '%')
                      or coalesce(t.publisher, '') ilike concat('%', cast(:query as text), '%')
                    )
                )
              )
              and (cast(:place as text) is null or w.place = cast(:place as text))
              and (cast(:occasion as text) is null or w.occasion = cast(:occasion as text))
              and (
                cast(:cursorAt as timestamptz) is null
                or case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end < cast(:cursorAt as timestamptz)
                or (
                  case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end = cast(:cursorAt as timestamptz)
                  and w.id < cast(:cursorId as uuid)
                )
              )
            order by
              case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end desc,
              w.id desc
            """, nativeQuery = true)
    List<WatchLogEntity> findFiltered(
            @Param("userId") UUID userId,
            @Param("titleId") UUID titleId,
            @Param("status") String status,
            @Param("origin") String origin,
            @Param("contentType") String contentType,
            @Param("ott") String ott,
            @Param("query") String query,
            @Param("place") String place,
            @Param("occasion") String occasion,
            @Param("cursorAt") OffsetDateTime cursorAt,
            @Param("cursorId") UUID cursorId,
            @Param("sortByHistory") boolean sortByHistory,
            Pageable pageable
    );

    @Query(value = """
            select * from watch_logs w
            where w.deleted_at is null
              and (cast(:userId as uuid) is null or w.user_id = cast(:userId as uuid))
              and (cast(:titleId as uuid) is null or w.title_id = cast(:titleId as uuid))
              and (cast(:status as text) is null or w.status = cast(:status as text))
              and (cast(:origin as text) is null or w.origin = cast(:origin as text))
              and (
                cast(:contentType as text) is null
                or exists (
                  select 1 from titles ct where ct.id = w.title_id and ct.type = cast(:contentType as text)
                )
                or (
                  cast(:contentType as text) = 'video'
                  and exists (select 1 from titles ct where ct.id = w.title_id and ct.type in ('movie', 'series'))
                )
              )
              and (cast(:ottPatterns as text[]) is null or coalesce(w.ott, '') ilike any (cast(:ottPatterns as text[])))
              and (
                cast(:query as text) is null
                or coalesce(w.note, '') ilike concat('%', cast(:query as text), '%')
                or coalesce(w.ott, '') ilike concat('%', cast(:query as text), '%')
                or exists (
                  select 1 from titles t
                  where t.id = w.title_id
                    and (
                      coalesce(t.name, '') ilike concat('%', cast(:query as text), '%')
                      or coalesce(t.author, '') ilike concat('%', cast(:query as text), '%')
                      or coalesce(t.publisher, '') ilike concat('%', cast(:query as text), '%')
                    )
                )
              )
              and (cast(:place as text) is null or w.place = cast(:place as text))
              and (cast(:occasion as text) is null or w.occasion = cast(:occasion as text))
              and (
                cast(:cursorAt as timestamptz) is null
                or case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end < cast(:cursorAt as timestamptz)
                or (
                  case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end = cast(:cursorAt as timestamptz)
                  and w.id < cast(:cursorId as uuid)
                )
              )
            order by
              case when cast(:sortByHistory as boolean) then w.updated_at else w.watched_at end desc,
              w.id desc
            """, nativeQuery = true)
    List<WatchLogEntity> findFilteredWithOttPatterns(
            @Param("userId") UUID userId,
            @Param("titleId") UUID titleId,
            @Param("status") String status,
            @Param("origin") String origin,
            @Param("contentType") String contentType,
            @Param("ottPatterns") String[] ottPatterns,
            @Param("query") String query,
            @Param("place") String place,
            @Param("occasion") String occasion,
            @Param("cursorAt") OffsetDateTime cursorAt,
            @Param("cursorId") UUID cursorId,
            @Param("sortByHistory") boolean sortByHistory,
            Pageable pageable
    );

    List<WatchLogEntity> findByUpdatedAtAfterOrDeletedAtAfter(OffsetDateTime updatedAt, OffsetDateTime deletedAt);

    @Query(value = """
            select * from watch_logs w
            where w.user_id = cast(:userId as uuid)
              and (w.updated_at > cast(:since as timestamptz) or w.deleted_at > cast(:since as timestamptz))
            order by w.updated_at desc
            """, nativeQuery = true)
    List<WatchLogEntity> findUserChangesAfter(@Param("userId") UUID userId, @Param("since") OffsetDateTime since);

    @Query(value = """
            select w.* from watch_logs w
            left join sync_deliveries d on d.entity_type = 'log' and d.entity_id = w.id
            where (cast(:userId as uuid) is null or w.user_id = cast(:userId as uuid))
              and (cast(:since as timestamptz) is null
                   or d.delivered_at > cast(:since as timestamptz))
            order by w.updated_at desc, w.id desc
            """, nativeQuery = true)
    List<WatchLogEntity> findForSyncDelivery(@Param("userId") UUID userId, @Param("since") OffsetDateTime since);

    Optional<WatchLogEntity> findByTitle_IdAndDeletedAtIsNull(UUID titleId);

    Optional<WatchLogEntity> findByTitle_IdAndUserIdAndDeletedAtIsNull(UUID titleId, UUID userId);

    Optional<WatchLogEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    List<WatchLogEntity> findByUserId(UUID userId);

    long countByUserIdAndDeletedAtIsNull(UUID userId);

    @Query(value = """
            select distinct on (w.title_id) w.title_id, w.season_poster_url, w.season_year
            from watch_logs w
            where w.title_id in (:titleIds)
              and w.deleted_at is null
              and (
                  (w.season_poster_url is not null and btrim(w.season_poster_url) <> '')
                  or w.season_year is not null
              )
            order by w.title_id, w.updated_at desc
            """, nativeQuery = true)
    List<Object[]> findLatestSeasonMetaByTitleIds(@Param("titleIds") List<UUID> titleIds);

    @Modifying
    @Query(value = "update watch_logs set user_id = cast(:userId as uuid) where user_id is null", nativeQuery = true)
    int assignUserToOrphanLogs(@Param("userId") UUID userId);

    @Modifying
    @Query(value = "delete from watch_logs where user_id = cast(:userId as uuid)", nativeQuery = true)
    int deleteByUserId(@Param("userId") UUID userId);

    @Query("""
            select w from WatchLogEntity w
            join fetch w.title t
            where w.userId = :userId
              and w.status = 'DONE'
              and w.origin = 'LOG'
              and w.deletedAt is null
              and w.watchedAt >= :since
            order by w.watchedAt desc
            """)
    List<WatchLogEntity> findTop50ForRecommendation(
            @Param("userId") UUID userId,
            @Param("since") OffsetDateTime since,
            Pageable pageable);

    @Query("""
            select w from WatchLogEntity w
            join fetch w.title
            where w.userId = :userId and w.status = 'DONE'
              and w.origin = 'LOG' and w.deletedAt is null
            order by w.watchedAt desc, w.updatedAt desc
            """)
    List<WatchLogEntity> findCompletedForRecommendation(@Param("userId") UUID userId, Pageable pageable);

    @Query("""
            select distinct t from WatchLogEntity w join w.title t
            where w.userId = :userId and w.origin = 'LOG' and w.deletedAt is null
            """)
    List<TitleEntity> findTitlesForRecommendationExclusion(@Param("userId") UUID userId);

    @Query("select count(w) from WatchLogEntity w where w.userId=:userId and w.status='DONE' and w.origin='LOG' and w.deletedAt is null")
    long countForRecommendation(@Param("userId") UUID userId);
}
