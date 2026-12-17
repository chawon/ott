package com.watchlog.api.book;

import com.watchlog.api.data4library.Data4LibraryClient;
import com.watchlog.api.data4library.Data4LibraryUnavailableException;
import com.watchlog.api.dto.TitleSearchItemDto;
import com.watchlog.api.googlebooks.GoogleBooksClient;
import com.watchlog.api.kakao.KakaoBookClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Service
public class PopularBookService {
    private static final int MAX_RANKS = 20;
    private final Data4LibraryClient loans;
    private final OpenLibraryClient openLibrary;
    private final KakaoBookClient kakao;
    private final GoogleBooksClient google;
    private final BookSearchService search;
    private final Clock clock;
    private final Ranking korean = new Ranking();
    private final Ranking english = new Ranking();

    @Autowired
    public PopularBookService(Data4LibraryClient loans, OpenLibraryClient openLibrary, KakaoBookClient kakao,
                              GoogleBooksClient google, BookSearchService search) {
        this(loans, openLibrary, kakao, google, search, Clock.systemUTC());
    }

    PopularBookService(Data4LibraryClient loans, OpenLibraryClient openLibrary, KakaoBookClient kakao,
                       GoogleBooksClient google, BookSearchService search, Clock clock) {
        this.loans = loans;
        this.openLibrary = openLibrary;
        this.kakao = kakao;
        this.google = google;
        this.search = search;
        this.clock = clock;
    }

    public List<TitleSearchItemDto> popular(String language, int limit) {
        var ranked = BookSearchService.prefersEnglish(language)
                ? english.get(this::englishBooks) : korean.get(this::koreanBooks);
        return search.resolveEditions(ranked.stream().limit(limit).toList());
    }

    private List<TitleSearchItemDto> koreanBooks() {
        var today = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Seoul"));
        return loans.popularIsbns(today, MAX_RANKS).stream()
                .flatMap(isbn -> kakao.search(isbn).stream().filter(it -> isbn.equals(it.isbn13()))
                        .filter(PopularBookService::hasCover).limit(1))
                .toList();
    }

    private List<TitleSearchItemDto> englishBooks() {
        var books = new LinkedHashMap<String, TitleSearchItemDto>();
        for (var work : openLibrary.weekly(MAX_RANKS)) {
            String query = work.isbn13() != null ? work.isbn13() : work.title() + " " + work.author();
            var editions = new LinkedHashMap<String, TitleSearchItemDto>();
            for (var book : google.englishEditions(query)) {
                if (!matches(work, book)) continue;
                String key = book.isbn13() != null ? book.isbn13() : "google:" + book.providerId();
                // A missing cover on another edition does not make the first one unambiguous.
                editions.merge(key, book, (a, b) -> hasCover(a) ? a : b);
            }
            if (editions.size() == 1) {
                var edition = editions.firstEntry();
                if (hasCover(edition.getValue())) books.putIfAbsent(edition.getKey(), edition.getValue());
            }
        }
        return List.copyOf(books.values());
    }

    private static boolean matches(OpenLibraryClient.Work work, TitleSearchItemDto book) {
        if (work.isbn13() != null) return work.isbn13().equals(book.isbn13());
        String title = normalized(work.title());
        String writer = normalized(work.author());
        if (book.author() == null || title.isEmpty() || writer.isEmpty() || !title.equals(normalized(book.name()))) {
            return false;
        }
        for (String author : book.author().split(",")) {
            if (writer.equals(normalized(author))) return true;
        }
        return false;
    }

    private static String normalized(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static boolean hasCover(TitleSearchItemDto book) {
        return book.posterUrl() != null && book.posterUrl().startsWith("https://");
    }

    /** One in-flight refresh per effective provider. No scheduled traffic and no per-limit caches. */
    private final class Ranking {
        private List<TitleSearchItemDto> lastGood = List.of();
        private Instant refreshAt = Instant.MIN;
        private CompletableFuture<List<TitleSearchItemDto>> pending;

        List<TitleSearchItemDto> get(Supplier<List<TitleSearchItemDto>> loader) {
            CompletableFuture<List<TitleSearchItemDto>> refresh;
            synchronized (this) {
                if (clock.instant().isBefore(refreshAt)) return lastGood;
                if (pending == null || pending.isDone()) {
                    pending = CompletableFuture.supplyAsync(() -> {
                        try {
                            return update(loader.get(), Duration.ofDays(1));
                        } catch (RestClientException | ResponseStatusException | Data4LibraryUnavailableException unavailable) {
                            // Do not log upstream exceptions (Data4Library request URLs include a key).
                            return update(List.of(), Duration.ofMinutes(15));
                        }
                    }, Thread::startVirtualThread);
                }
                refresh = pending;
            }
            try {
                // A slow provider cannot make the tab wait for 20 sequential lookups.
                return refresh.get(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (TimeoutException timeout) {
                // The same in-flight request can still populate the cache.
            } catch (ExecutionException unexpected) {
                throw new CompletionException(unexpected.getCause());
            }
            synchronized (this) {
                return lastGood;
            }
        }

        private synchronized List<TitleSearchItemDto> update(List<TitleSearchItemDto> result, Duration ttl) {
            if (!result.isEmpty()) lastGood = result;
            refreshAt = clock.instant().plus(ttl);
            return lastGood;
        }
    }
}
