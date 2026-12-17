package com.watchlog.api.book;

import com.watchlog.api.data4library.Data4LibraryClient;
import com.watchlog.api.data4library.Data4LibraryProperties;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.TitleSearchItemDto;
import com.watchlog.api.googlebooks.GoogleBooksClient;
import com.watchlog.api.googlebooks.GoogleBooksProperties;
import com.watchlog.api.kakao.KakaoBookClient;
import com.watchlog.api.kakao.KakaoProperties;
import com.watchlog.api.repo.TitleRepository;
import com.watchlog.api.tmdb.TmdbClient;
import com.watchlog.api.web.TitleController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PopularBookServiceTest {
    private static final String ISBN = "9780140328721";
    private static final String OTHER = "9780439554930";
    private static final String COVER = "https://example.org/cover.jpg";
    private static final String POPULAR = "/api/titles/popular";
    private static final Instant NOW = Instant.parse("2026-12-16T15:10:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-17");
    private final Clock clock = mock(Clock.class);
    private final TitleRepository titles = mock(TitleRepository.class);
    private final Data4LibraryClient loans = mock(Data4LibraryClient.class);
    private final OpenLibraryClient open = mock(OpenLibraryClient.class);
    private final GoogleBooksClient google = mock(GoogleBooksClient.class);
    private final KakaoBookClient kakao = mock(KakaoBookClient.class);
    private final BookSearchService search = new BookSearchService(kakao, google, titles);
    private final PopularBookService popular = new PopularBookService(loans, open, kakao, google, search, clock);

    PopularBookServiceTest() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    void requestsThirtyCompletedKoreanDaysForAdultsAndMatchesOnlyTheSameKakaoIsbnWithCover() {
        var builder = RestClient.builder().baseUrl("https://catalog.invalid");
        var http = MockRestServiceServer.bindTo(builder).build();
        http.expect(requestTo("https://catalog.invalid/api/loanItemSrch?authKey=test&format=json"
                        + "&startDt=2026-11-17&endDt=2026-12-16&from_age=20&to_age=99&pageNo=1&pageSize=20"))
                .andRespond(withSuccess("""
                    {"response":{"docs":[
                     {"doc":{"isbn13":"9780140328721","bookImageURL":"https://ignored.invalid"}},
                     {"doc":{"isbn13":"9780140328721"}},{"doc":{"isbn13":"9780140328722"}},
                     {"doc":{"isbn13":"0140328726"}},{"doc":{"isbn13":"9780439554930"}}]}}
                    """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("query", ISBN)).andRespond(withSuccess("""
                {"documents":[{"title":"Wrong edition","isbn":"9780439554930","thumbnail":"https://wrong.invalid"},
                {"title":"Right","isbn":"9780140328721","thumbnail":"https://example.org/cover.jpg"}]}
                """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("query", OTHER)).andRespond(withSuccess("""
                {"documents":[{"title":"No cover","isbn":"9780439554930"}]}
                """, MediaType.APPLICATION_JSON));

        var rest = builder.build();
        var ranking = new Data4LibraryClient(null, rest, new Data4LibraryProperties(null, "test"));
        var service = new PopularBookService(ranking, open, new KakaoBookClient(rest, new KakaoProperties(null, "test")),
                google, search, clock);
        assertThat(service.popular(null, 6)).singleElement().satisfies(book -> {
            assertThat(book.provider()).isEqualTo("KAKAO");
            assertThat(book.isbn13()).isEqualTo(ISBN);
            assertThat(book.posterUrl()).isEqualTo(COVER);
            assertThat(book.titleId()).isNull();
        });
        assertThat(service.popular("ko", 6)).hasSize(1);
        verifyNoInteractions(google, open);
        http.verify();
    }

    @Test
    void englishRequiresOneEditionAndRetainsSourceAfterAnotherDeviceAddsTheIsbn() {
        var builder = RestClient.builder().baseUrl("https://catalog.invalid");
        var http = MockRestServiceServer.bindTo(builder).build();
        http.expect(requestTo("https://catalog.invalid/trending/weekly.json?limit=20"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("User-Agent",
                        containsString("contact@ottline.app")))
                .andRespond(withSuccess("""
                {"works":[{"title":"First","author_name":["Ada Writer"]},
                  {"isbn":["0439554934","9780439554930"]},
                  {"isbn":["9780140328721","9780439554930"]},{"title":"No author"},
                  {"title":"Ambiguous","author_name":["Ada Writer"]}]}
                """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("q", "First%20Ada%20Writer")).andExpect(queryParam("langRestrict", "en"))
                .andExpect(queryParam("printType", "books")).andRespond(withSuccess("""
                {"totalItems":3,"items":[
                  {"id":"translated","volumeInfo":{"title":"First","authors":["Ada Writer"],"language":"fr"}},
                  {"id":"wrong","volumeInfo":{"title":"First","authors":["Other Writer"],"language":"en"}},
                  {"id":"A","volumeInfo":{"title":"First!","authors":["Ada Writer"],"language":"en",
                     "industryIdentifiers":[{"type":"ISBN_13","identifier":"9780140328721"}],
                     "imageLinks":{"thumbnail":"http://example.org/cover.jpg"}}}]}
                """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("q", "isbn%3A" + OTHER)).andRespond(withSuccess("""
                {"totalItems":1,"items":[{"id":"B","volumeInfo":{"title":"First","language":"en",
                  "industryIdentifiers":[{"type":"ISBN_13","identifier":"9780439554930"}],
                  "imageLinks":{"thumbnail":"https://example.org/other.jpg"}}}]}
                """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("q", "Ambiguous%20Ada%20Writer")).andRespond(withSuccess("""
                {"totalItems":2,"items":[
                 {"id":"C","volumeInfo":{"title":"Ambiguous","language":"en","authors":["Ada Writer"],
                   "imageLinks":{"thumbnail":"https://example.org/cover.jpg"}}},
                 {"id":"D","volumeInfo":{"title":"Ambiguous","language":"en","authors":["Ada Writer"]}}]}
                """, MediaType.APPLICATION_JSON));

        var rest = builder.build();
        var service = new PopularBookService(loans, new OpenLibraryClient(rest), kakao,
                new GoogleBooksClient(rest, new GoogleBooksProperties(null, "test")), search, clock);
        assertThat(service.popular("en-GB", 1)).singleElement().satisfies(book -> {
            assertThat(book.providerId()).isEqualTo("A");
            assertThat(book.titleId()).isNull();
        });
        var existing = new TitleEntity(UUID.randomUUID(), TitleType.book, "Previous edition");
        existing.setProvider("NAVER");
        existing.setProviderId("0140328726");
        when(titles.resolveExternalTitle("GOOGLE_BOOKS", "A", TitleType.book, "0140328726", ISBN))
                .thenReturn(Optional.of(existing));
        var cached = service.popular("en", 6);
        assertThat(cached).extracting(TitleSearchItemDto::provider).containsExactly("NAVER", "GOOGLE_BOOKS");
        assertThat(cached.getFirst().titleId()).isEqualTo(existing.getId());
        assertThat(cached.getFirst().sourceUrl()).isEqualTo("https://books.google.com/books?id=A");
        assertThat(cached.getLast().titleId()).isNull();
        assertThat(cached.getLast().isbn13()).isEqualTo(OTHER);
        verifyNoInteractions(kakao, loans);
        http.verify();
    }

    @Test
    void routesOldVideoAndBookRequestsByLanguageCapabilityAndBoundedLimit() throws Exception {
        var tmdb = mock(TmdbClient.class);
        var video = mock(TmdbClient.SearchItem.class);
        when(video.mediaTypeValue()).thenReturn("tv");
        when(video.idValue()).thenReturn(123L);
        when(tmdb.availablePopular("en-US", 6)).thenReturn(List.of(video));
        var mvc = MockMvcBuilders.standaloneSetup(new TitleController(null, tmdb, search, popular)).build();
        mvc.perform(get(POPULAR).header("Accept-Language", "en-US")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].type").value("series")).andExpect(jsonPath("$[0].providerId").value("123"));
        mvc.perform(get(POPULAR).param("type", "video").param("limit", "999"));
        mvc.perform(get(POPULAR).param("type", "other").param("limit", "0"));
        verify(tmdb).availablePopular(null, 20);
        verify(tmdb).availablePopular(null, 1);
        verifyNoInteractions(loans, open);
        var ids = IntStream.range(0, 20).mapToObj(Integer::toString).toList();
        when(loans.popularIsbns(TODAY, 20)).thenReturn(ids);
        when(kakao.search(anyString())).thenAnswer(call -> List.of(book(call.getArgument(0))));
        mvc.perform(get(POPULAR).param("type", "book").param("limit", "-1"))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get(POPULAR).param("type", "book").header("Accept-Language", "en")
                        .header("X-Client-Platform", "ios_native"))
                .andExpect(jsonPath("$.length()").value(6)).andExpect(jsonPath("$[0].provider").value("KAKAO"));
        mvc.perform(get(POPULAR).param("type", "book").param("limit", "60").header("Accept-Language", "ko"))
                .andExpect(jsonPath("$.length()").value(20));
        mvc.perform(get(POPULAR).param("type", "book").header("Accept-Language", "en")
                        .header("X-Client-Platform", "ios_native")
                        .header("X-Book-Search-Capability", "google_books_v1"))
                .andExpect(status().isOk()).andExpect(content().json("[]"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Vary", containsString("X-Book-Search-Capability")));
        verify(loans).popularIsbns(TODAY, 20);
        verify(kakao, times(20)).search(anyString());
        verify(open).weekly(20);
    }

    @Test
    void concurrentColdRequestsAndExpiryShareOneRefreshPerLanguage() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(loans.popularIsbns(any(), eq(20))).thenAnswer(call -> {
            started.countDown();
            assertThat(release.await(3, TimeUnit.SECONDS)).isTrue();
            return List.of(ISBN);
        });
        when(kakao.search(ISBN)).thenReturn(List.of(book(ISBN)));
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var requests = IntStream.range(0, 12).mapToObj(i -> pool.submit(() -> popular.popular("ko", 6))).toList();
            assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(popular.popular("en", 6)).isEmpty();
            release.countDown();
            for (var request : requests) assertThat(request.get(5, TimeUnit.SECONDS)).hasSize(1);
        } finally {
            release.countDown();
        }
        when(clock.instant()).thenReturn(NOW.plusSeconds(86399));
        assertThat(popular.popular("ko", 1)).hasSize(1);
        verify(loans).popularIsbns(TODAY, 20);
        when(clock.instant()).thenReturn(NOW.plusSeconds(86400));
        assertThat(popular.popular("ko", 6)).hasSize(1);
        verify(loans).popularIsbns(TODAY.plusDays(1), 20);
        verify(kakao, times(2)).search(ISBN);
    }

    @Test
    void englishRankingRetriesAfterBackoffAndGoogleFailureAlsoFallsBack() {
        var builder = RestClient.builder().baseUrl("https://catalog.invalid");
        var http = MockRestServiceServer.bindTo(builder).build();
        http.expect(requestTo("https://catalog.invalid/trending/weekly.json?limit=20"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        http.expect(requestTo("https://catalog.invalid/trending/weekly.json?limit=20"))
                .andRespond(withSuccess("""
                        {"works":[{"isbn":["9780140328721"]}]}
                        """, MediaType.APPLICATION_JSON));
        http.expect(queryParam("q", "isbn%3A" + ISBN)).andRespond(withServerError());
        var rest = builder.build();
        var service = new PopularBookService(loans, new OpenLibraryClient(rest), kakao,
                new GoogleBooksClient(rest, new GoogleBooksProperties(null, "test")), search, clock);
        assertThat(service.popular("en", 6)).isEmpty();
        when(clock.instant()).thenReturn(NOW.plusSeconds(899));
        assertThat(service.popular("en", 6)).isEmpty();
        when(clock.instant()).thenReturn(NOW.plusSeconds(900));
        assertThat(service.popular("en", 6)).isEmpty();
        http.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"429", "503", "timeout", "no-match"})
    void failuresReturnEmptyOrPreviouslyMatchedBooksAndDoNotHammerSources(String failure) {
        when(loans.popularIsbns(any(), eq(20))).thenReturn(List.of(ISBN));
        when(kakao.search(ISBN)).thenReturn(List.of(book(ISBN)));
        assertThat(popular.popular("ko", 6)).containsExactly(book(ISBN));
        when(clock.instant()).thenReturn(NOW.plusSeconds(86400));
        switch (failure) {
            case "timeout" -> when(loans.popularIsbns(any(), eq(20))).thenThrow(new ResourceAccessException("timeout"));
            case "no-match" -> when(kakao.search(ISBN)).thenReturn(List.of(book(OTHER)));
            default -> when(kakao.search(ISBN)).thenThrow(
                    new ResponseStatusException(HttpStatus.valueOf(Integer.parseInt(failure))));
        }
        var cold = new PopularBookService(loans, open, kakao, google, search, clock);
        for (int i = 0; i < 3; i++) {
            assertThat(popular.popular("ko", 6)).containsExactly(book(ISBN));
            assertThat(cold.popular("ko", 6)).isEmpty();
        }
        verify(loans, times(3)).popularIsbns(any(), eq(20));
    }

    private static TitleSearchItemDto book(String id) {
        return new TitleSearchItemDto("KAKAO", id, TitleType.book, "Book", null, COVER,
                null, null, null, null, id, null);
    }
}
