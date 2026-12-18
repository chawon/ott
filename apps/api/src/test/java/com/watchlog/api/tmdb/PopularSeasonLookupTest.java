package com.watchlog.api.tmdb;

import com.watchlog.api.book.PopularBookService;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.TitleSearchItemDto;
import com.watchlog.api.web.TitleController;
import com.watchlog.api.web.TmdbController;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PopularSeasonLookupTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String PATH = "/api/titles/popular";
    private static final String OPT_IN = "?includeLatestSeason=true&limit=2";
    private static final Instant BEFORE_MIDNIGHT = Instant.parse("2026-12-17T14:59:59Z");

    @Test
    void optInKeepsOriginalVideoOrderAndMetadataAndUsesLocalizedSeasonsOnlyForSeries() throws Exception {
        var builder = RestClient.builder().baseUrl("https://tmdb.invalid");
        var server = MockRestServiceServer.bindTo(builder).build();
        var client = new TmdbClient(builder.build(), new TmdbProperties(null, "test", null, null));
        var books = mock(PopularBookService.class);
        var mvc = MockMvcBuilders.standaloneSetup(new TitleController(null, client, null, books),
                new TmdbController(client)).build();

        // Deliberately use the same numeric TMDB ID for the movie and TV show.
        String movie = """
            {"id":7,"media_type":"movie","title":"Film","original_language":"ko","release_date":"2010-02-01"}
            """;
        String series = """
            {"id":7,"media_type":"tv","name":"Series","original_language":"ko","first_air_date":"2016-02-01",
             "poster_path":"/series.jpg","overview":"Original summary"}
            """;
        String details = """
            {"seasons":[
              {"season_number":0,"air_date":"2024-12-01","episode_count":1},
              {"season_number":1,"air_date":"2016-02-01","episode_count":16},
              {"season_number":2,"name":"Second","air_date":"2025-12-01","episode_count":8,"poster_path":"/two.jpg"},
              {"season_number":3,"air_date":"2099-01-01","episode_count":12}]}
            """;
        server.expect(queryParam("language", "en-US")).andRespond(withSuccess(results(movie), MediaType.APPLICATION_JSON));
        server.expect(queryParam("language", "en-US")).andRespond(withSuccess(results(series), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://tmdb.invalid/tv/7?language=en-US"))
                .andRespond(withSuccess(details, MediaType.APPLICATION_JSON));
        server.expect(queryParam("language", "ko-KR")).andRespond(withSuccess(results(movie), MediaType.APPLICATION_JSON));
        server.expect(queryParam("page", "2")).andRespond(withSuccess(results(""), MediaType.APPLICATION_JSON));
        server.expect(queryParam("language", "ko-KR")).andRespond(withSuccess(results(series), MediaType.APPLICATION_JSON));
        server.expect(queryParam("page", "2")).andRespond(withSuccess(results(""), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://tmdb.invalid/tv/7?language=ko-KR"))
                .andRespond(withSuccess(details.replace("Second", "두 번째"), MediaType.APPLICATION_JSON));
        server.expect(queryParam("query", "Series")).andRespond(withSuccess(results(series), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://tmdb.invalid/tv/7?language=en-US"))
                .andRespond(withSuccess(details, MediaType.APPLICATION_JSON));

        var original = request(mvc, PATH, "en-US");
        assertThat(original).doesNotContain("latestSeason");
        assertThat(request(mvc, PATH + "?includeLatestSeason=false", "en-US")).isEqualTo(original);
        var enriched = JSON.readTree(request(mvc, PATH + OPT_IN, "en"));
        assertThat(enriched.size()).isEqualTo(2);
        assertThat(enriched.get(0).has("latestSeason")).isFalse();
        var show = (tools.jackson.databind.node.ObjectNode) enriched.get(1);
        assertThat(show.path("year").asInt()).isEqualTo(2016);
        assertThat(show.path("posterUrl").asString()).endsWith("/series.jpg");
        var season = show.remove("latestSeason");
        assertThat(season).isEqualTo(JSON.readTree("""
                {"seasonNumber":2,"name":"Second","year":2025,"episodeCount":8,
                 "posterUrl":"https://image.tmdb.org/t/p/w342/two.jpg"}
                """));
        assertThat(enriched).isEqualTo(JSON.readTree(original));
        assertThat(request(mvc, PATH + OPT_IN, "en-US,en;q=0.9")).contains("Second");
        assertThat(request(mvc, PATH + OPT_IN, "ko")).contains("두 번째").doesNotContain("Second");
        assertThat(request(mvc, PATH, "en-US")).isEqualTo(original);
        assertThat(request(mvc, "/api/titles/search?q=Series&includeLatestSeason=true", "en-US"))
                .doesNotContain("latestSeason");
        when(books.popular("ko", 2)).thenReturn(List.of(new TitleSearchItemDto("KAKAO", "book", TitleType.book,
                "Book", null, null, null, null, null, null, null, null)));
        assertThat(request(mvc, PATH + OPT_IN + "&type=book", "ko")).contains("KAKAO").doesNotContain("latestSeason");
        var manual = JSON.readTree(request(mvc, "/api/tmdb/tv/7/seasons", "en-US"));
        assertThat(manual.size()).isEqualTo(4);
        assertThat(manual.get(2)).isEqualTo(season);
        server.verify();
    }

    @Test
    void requiresAValidReleasedRegularSeasonWithEpisodesAndChoosesMostRecentStart() {
        var show = new TmdbClient.TvDetails();
        var today = LocalDate.of(2026, 12, 18);
        show.seasons = List.of(season(0, "2026-12-17", 10), season(1, "2016-01-01", 2),
                season(2, null, 3), season(3, "", 2), season(4, "2026-02-30", 2),
                season(5, "2026-12-19", 8), season(6, "2026-12-17", 0), season(7, "2026-12-17", null));
        assertThat(PopularSeasonLookup.latest(show, today)).isNull();
        var newest = season(4, "2026-12-18", 8);
        var previous = season(2, "2026-12-17", 1);
        show.seasons = List.of(season(5, "2026-12-16", 12), newest, previous, season(3, "2026-12-18", 1));
        assertThat(PopularSeasonLookup.latest(show, today)).isSameAs(newest);
        show.lastEpisode = new TmdbClient.LastEpisode();
        show.lastEpisode.seasonNumber = 2;
        show.lastEpisode.episodeNumber = 1;
        assertThat(PopularSeasonLookup.latest(show, today)).isSameAs(previous);
        show.lastEpisode.episodeNumber = 0;
        assertThat(PopularSeasonLookup.latest(show, today)).isNull();
    }

    @Test
    void koreaMidnightReevaluatesFutureSeasonEvenWhenEarlierLookupFoundNone() {
        var client = mock(TmdbClient.class);
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(BEFORE_MIDNIGHT);
        var lookup = new PopularSeasonLookup(client, clock, Duration.ofSeconds(1));
        var show = new TmdbClient.TvDetails();
        show.seasons = List.of(season(2, "2026-12-18", 1));
        when(client.seasonDetails(7, "ko-KR")).thenReturn(show);
        when(client.seasonItem(any())).thenCallRealMethod();
        var items = List.of(tv(7));
        assertThat(lookup.lookup(items, "ko-KR")).isEmpty();
        assertThat(lookup.lookup(items, "ko-KR")).isEmpty();
        verify(client).seasonDetails(7, "ko-KR");
        when(clock.instant()).thenReturn(BEFORE_MIDNIGHT.plusSeconds(1));
        assertThat(lookup.lookup(items, "ko-KR").get(7L))
                .isEqualTo(new TmdbClient.SeasonItem(2, null, 1, null, 2026));
        verify(client, times(2)).seasonDetails(7, "ko-KR");
    }

    @Test
    void concurrentRequestsShareOneLoadPerSeriesAndTimeoutDoesNotHideOtherResults() throws Exception {
        var client = mock(TmdbClient.class);
        var clock = mock(Clock.class);
        when(clock.instant()).thenReturn(BEFORE_MIDNIGHT.minusSeconds(3600));
        var lookup = new PopularSeasonLookup(client, clock, Duration.ofMillis(300));
        var show = new TmdbClient.TvDetails();
        show.seasons = List.of(season(2, "2025-01-01", 2));
        var started = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        when(client.seasonItem(any())).thenCallRealMethod();
        when(client.seasonDetails(anyLong(), eq("ko-KR"))).thenAnswer(call -> {
            long id = call.getArgument(0);
            if (id < 3) {
                started.countDown();
                if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("blocked season lookup");
            }
            if (id == 3) throw new ResourceAccessException("simulated outage");
            return show;
        });
        var items = List.of(tv(1), tv(2), tv(3), tv(4), tv(4));
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = IntStream.range(0, 12).mapToObj(i -> executor.submit(() -> lookup.lookup(items, "ko-KR"))).toList();
            try {
                assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
                for (var call : calls) assertThat(call.get(2, TimeUnit.SECONDS)).containsOnlyKeys(4L);
            } finally {
                release.countDown();
            }
        }
        assertThat(lookup.lookup(items, "ko-KR")).containsOnlyKeys(1L, 2L, 4L);
        for (int id = 1; id <= 4; id++) verify(client).seasonDetails(id, "ko-KR");
        when(clock.instant()).thenReturn(BEFORE_MIDNIGHT.minusSeconds(3300));
        assertThat(lookup.lookup(items, "ko-KR")).containsOnlyKeys(1L, 2L, 4L);
        verify(client, times(2)).seasonDetails(3L, "ko-KR");
        verify(client).seasonDetails(4L, "ko-KR");
    }

    private static String request(MockMvc mvc, String path, String language) throws Exception {
        return mvc.perform(get(path).header("Accept-Language", language)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String results(String item) {
        return "{\"results\":[" + item + "]}";
    }

    private static TmdbClient.SearchItem tv(long id) {
        var item = new TmdbClient.SearchItem();
        item.id = id;
        item.mediaType = "tv";
        return item;
    }

    private static TmdbClient.SeasonSummary season(int number, String date, Integer episodes) {
        var item = new TmdbClient.SeasonSummary();
        item.seasonNumber = number;
        item.airDate = date;
        item.episodeCount = episodes;
        return item;
    }
}
