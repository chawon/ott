package com.watchlog.api.tmdb;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Optional enrichment only. Never attach mutable season state to cached TMDB ranking items. */
final class PopularSeasonLookup {
    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    private static final int MAX_ENTRIES = 256;
    private static final Duration FAILURE_TTL = Duration.ofMinutes(5);
    private final TmdbClient client;
    private final Clock clock;
    private final Duration waitBudget;
    private final Semaphore capacity = new Semaphore(20);
    private final LinkedHashMap<Key, CompletableFuture<Result>> cache = new LinkedHashMap<>(32, 0.75f, true);

    PopularSeasonLookup(TmdbClient client, Clock clock, Duration waitBudget) {
        this.client = client;
        this.clock = clock;
        this.waitBudget = waitBudget;
    }

    Map<Long, TmdbClient.SeasonItem> lookup(List<TmdbClient.SearchItem> items, String language) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), KOREA);
        var pending = new LinkedHashMap<Long, CompletableFuture<Result>>();
        for (var item : items) {
            if ("tv".equals(item.mediaTypeValue()) && item.idValue() != null) {
                pending.computeIfAbsent(item.idValue(), id -> request(new Key(id, language, today)));
            }
        }
        // One shared deadline for the whole list. A slow lookup can still warm the next request.
        try {
            CompletableFuture.allOf(pending.values().toArray(CompletableFuture[]::new))
                    .get(waitBudget.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (TimeoutException | ExecutionException ignored) {
            // Use every completed result independently, including those after a slow series in the list.
        }
        var ready = new LinkedHashMap<Long, TmdbClient.SeasonItem>();
        pending.forEach((id, future) -> {
            if (!future.isCompletedExceptionally()) {
                var result = future.getNow(null);
                if (result != null && result.season() != null) ready.put(id, result.season());
            }
        });
        return ready;
    }

    private synchronized CompletableFuture<Result> request(Key key) {
        var cached = cache.get(key);
        if (cached != null && !cached.isCompletedExceptionally()) {
            var result = cached.getNow(null);
            if (result == null || result.expiresAt().isAfter(clock.instant())) return cached;
        }
        if (!capacity.tryAcquire()) return CompletableFuture.completedFuture(null);
        var future = CompletableFuture.supplyAsync(() -> {
            try {
                var show = client.seasonDetails(key.id(), key.language());
                var season = latest(show, key.today());
                return new Result(season == null ? null : client.seasonItem(season),
                        key.today().plusDays(1).atStartOfDay(KOREA).toInstant());
            } catch (RuntimeException unavailable) {
                return new Result(null, clock.instant().plus(FAILURE_TTL));
            } finally {
                capacity.release();
            }
        }, Thread::startVirtualThread);
        cache.put(key, future);
        if (cache.size() > MAX_ENTRIES) cache.pollFirstEntry();
        return future;
    }

    static TmdbClient.SeasonSummary latest(TmdbClient.TvDetails show, LocalDate today) {
        if (show == null || show.seasons == null) return null;
        TmdbClient.SeasonSummary best = null;
        LocalDate newest = null;
        for (var season : show.seasons) {
            if (season == null || season.seasonNumber == null || season.seasonNumber < 2
                    || season.episodeCount == null || season.episodeCount < 1 || season.airDate == null) continue;
            var last = show.lastEpisode;
            if (last != null && last.seasonNumber != null && last.seasonNumber > 0
                    && (season.seasonNumber > last.seasonNumber || season.seasonNumber.equals(last.seasonNumber)
                    && last.episodeNumber != null && last.episodeNumber < 1)) continue;
            LocalDate date;
            try {
                date = LocalDate.parse(season.airDate);
            } catch (DateTimeParseException unknown) {
                continue;
            }
            if (date.getYear() < 1 || date.isAfter(today)) continue;
            if (newest == null || date.isAfter(newest)
                    || date.equals(newest) && season.seasonNumber > best.seasonNumber) {
                best = season;
                newest = date;
            }
        }
        return best;
    }

    private record Key(long id, String language, LocalDate today) {}
    private record Result(TmdbClient.SeasonItem season, Instant expiresAt) {}
}
