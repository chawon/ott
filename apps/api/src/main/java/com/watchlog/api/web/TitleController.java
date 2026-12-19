package com.watchlog.api.web;

import com.watchlog.api.dto.TitleDto;
import com.watchlog.api.dto.TitleSearchItemDto;
import com.watchlog.api.dto.TmdbSeasonDto;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.book.BookSearchService;
import com.watchlog.api.book.PopularBookService;
import jakarta.servlet.http.HttpServletResponse;
import com.watchlog.api.service.TitleService;
import com.watchlog.api.tmdb.TmdbClient;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/titles")
public class TitleController {

    private final TitleService titleService;
    private final TmdbClient tmdbClient;
    private final BookSearchService bookSearchService;
    private final PopularBookService popularBooks;

    public TitleController(
            TitleService titleService,
            TmdbClient tmdbClient,
            BookSearchService bookSearchService,
            PopularBookService popularBooks
    ) {
        this.titleService = titleService;
        this.tmdbClient = tmdbClient;
        this.bookSearchService = bookSearchService;
        this.popularBooks = popularBooks;
    }

    @GetMapping("/search")
    public List<TitleSearchItemDto> search(
            @RequestParam("q") String q,
            @RequestParam(value = "type", required = false) String type,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language,
            @RequestHeader(value = "X-Client-Platform", required = false) String platform,
            @RequestHeader(value = "X-Book-Search-Capability", required = false) String bookSearchCapability
    ) {
        String normalized = type == null ? null : type.trim().toLowerCase();

        if ("book".equals(normalized)) {
            return bookSearchService.search(q, bookLanguage(language, platform, bookSearchCapability));
        }

        return tmdbClient.searchMulti(q, language).stream()
                .filter(item -> {
                    String mType = item.mediaTypeValue();
                    if (normalized != null && !normalized.isBlank()) {
                        return normalized.equals(mType);
                    }
                    return "movie".equals(mType) || "tv".equals(mType);
                })
                .map(item -> fromTmdbItem(item, null))
                .collect(Collectors.toList());
    }

    @GetMapping("/popular")
    public List<TitleSearchItemDto> popular(
            @RequestParam(value = "limit", defaultValue = "6") int limit,
            @RequestParam(value = "includeLatestSeason", required = false) String includeLatestSeason,
            @RequestParam(value = "type", required = false) String type,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language,
            @RequestHeader(value = "X-Client-Platform", required = false) String platform,
            @RequestHeader(value = "X-Book-Search-Capability", required = false) String bookSearchCapability,
            HttpServletResponse response
    ) {
        int safeLimit = Math.max(1, Math.min(limit, 20));
        if ("book".equalsIgnoreCase(type == null ? "" : type.trim())) {
            response.addHeader(HttpHeaders.VARY, "Accept-Language, X-Client-Platform, X-Book-Search-Capability");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return popularBooks.popular(bookLanguage(language, platform, bookSearchCapability), safeLimit);
        }
        var items = tmdbClient.availablePopular(language, safeLimit);
        Map<Long, TmdbClient.SeasonItem> latest;
        if ("true".equalsIgnoreCase(includeLatestSeason)) {
            response.addHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE);
            latest = tmdbClient.latestPopularSeasons(items, language);
        } else {
            latest = Map.of();
        }
        return items.stream().map(item -> fromTmdbItem(item,
                "tv".equals(item.mediaTypeValue()) ? latest.get(item.idValue()) : null)).toList();
    }

    private static String bookLanguage(String language, String platform, String capability) {
        // Older native binaries cannot render Google's required search attribution and links.
        return "ios_native".equals(platform) && !"google_books_v1".equals(capability) ? "ko" : language;
    }

    @GetMapping("/{id}")
    public TitleDto get(@PathVariable UUID id) {
        return TitleDto.from(titleService.require(id));
    }

    private String tmdbPosterUrl(String path) {
        if (path == null || path.isBlank()) return null;
        return "https://image.tmdb.org/t/p/w342" + path;
    }

    private TitleSearchItemDto fromTmdbItem(TmdbClient.SearchItem item, TmdbClient.SeasonItem season) {
        String mType = item.mediaTypeValue();
        boolean isTv = "tv".equals(mType);
        return new TitleSearchItemDto(
                "TMDB",
                String.valueOf(item.idValue()),
                isTv ? TitleType.series : TitleType.movie,
                item.displayName(),
                item.displayYear(),
                tmdbPosterUrl(item.posterPathValue()),
                item.overviewValue(),
                null, null, null, null, null, null, null,
                season == null ? null : new TmdbSeasonDto(season.seasonNumber(), season.name(),
                        season.episodeCount(), season.posterUrl(), season.year())
        );
    }

}
