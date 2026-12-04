package com.watchlog.api.web;

import com.watchlog.api.chatgpt.ChatGptProperties;
import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.repo.ChatGptAuthorizationCodeRepository;
import com.watchlog.api.repo.WatchLogRepository;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptOAuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.LogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChatGptTimelineControllerTest {
    private static final String API = "/api/chatgpt/timeline/logs";
    private static final String ISSUER = "https://ottline.example/chatgpt/oauth";
    private static final String RESOURCE = "https://ottline.example/chatgpt/mcp";
    private static final String CALLBACK = "https://client.example/oauth/callback";
    private static final UUID USER = UUID.randomUUID();
    private static final UUID DEVICE = UUID.randomUUID();
    private static final String SAMPLE_NOTE = "private note fixture";

    private final WatchLogRepository logs = mock(WatchLogRepository.class);
    private final AuthService auth = mock(AuthService.class);
    private final ChatGptProperties properties = new ChatGptProperties();
    private ChatGptTokenService tokens;
    private ChatGptOAuthService oauth;
    private MockMvc http;

    @BeforeEach
    void setup() {
        properties.setAppSecret("local-oauth-test-secret");
        properties.setOauthIssuer(ISSUER);
        properties.setResourceServerUrl(RESOURCE);
        tokens = new ChatGptTokenService(properties);
        oauth = new ChatGptOAuthService(properties, mock(ChatGptAuthorizationCodeRepository.class), tokens, auth);
        http = MockMvcBuilders.standaloneSetup(
                new ChatGptTimelineController(tokens, auth, new LogService(logs, null, null, null)),
                new ChatGptOAuthController(oauth, properties)
        ).build();
    }

    @Test
    void existingGrantWithoutContextFiltersReturnsOnlyBasicFields() throws Exception {
        var title = new TitleEntity(UUID.randomUUID(), TitleType.movie, "Sample film");
        title.setYear(2025);
        title.setPosterUrl("https://image.tmdb.org/t/p/w342/sample.jpg");
        var log = new WatchLogEntity(UUID.randomUUID(), title, Status.DONE);
        log.setNote(SAMPLE_NOTE);
        log.setPlace(Place.HOME);
        log.setOccasion(Occasion.ALONE);
        log.setRating(new BigDecimal("4.5"));
        log.setOtt("Netflix");
        log.setWatchedAt(OffsetDateTime.parse("2026-12-03T15:00:00Z"));

        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        when(logs.findFiltered(USER, null, "DONE", null, "movie", "Netflix", null,
                null, null, null, null, false, PageRequest.of(0, 20))).thenReturn(List.of(log));

        http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + legacyToken(List.of("timeline.read")))
                        .header("X-User-Id", UUID.randomUUID().toString())
                        .header("X-Device-Id", UUID.randomUUID().toString())
                        .queryParam("titleType", "movie")
                        .queryParam("status", "DONE")
                        .queryParam("ott", "Netflix")
                        .queryParam("q", SAMPLE_NOTE))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(content().json("""
                        [{
                          "title":{"name":"Sample film","type":"movie","year":2025,
                                   "posterUrl":"https://image.tmdb.org/t/p/w342/sample.jpg"},
                          "status":"DONE","rating":3,"ott":"Netflix","watchedAt":"2026-12-04"
                        }]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void linkedAccountWithNoMatchingRecordsReceivesEmptyArray() throws Exception {
        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + legacyToken(List.of("timeline.read"))))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void requestedContextFiltersRequireExplicitConsentBeforeQueryingTimeline() throws Exception {
        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        String token = legacyToken(List.of("timeline.read"));
        for (var filter : Map.of("place", "HOME", "occasion", "ALONE").entrySet()) {
            http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                            .queryParam(filter.getKey(), filter.getValue()))
                    .andExpect(status().isForbidden())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andExpect(content().json("{\"error\":\"context_consent_required\"}", JsonCompareMode.STRICT));
        }
        verifyNoInteractions(logs);
    }

    @Test
    void onlyAnOptedInGrantCanUseAndReadPrivateContextOnTheSameDevice() throws Exception {
        var title = new TitleEntity(UUID.randomUUID(), TitleType.series, "Example series");
        var log = new WatchLogEntity(UUID.randomUUID(), title, Status.IN_PROGRESS);
        log.setWatchedAt(OffsetDateTime.parse("2026-12-03T15:00:00Z"));
        log.setSeasonNumber(2);
        log.setEpisodeNumber(4);
        log.setNote(SAMPLE_NOTE);
        log.setPlace(Place.HOME);
        log.setOccasion(Occasion.ALONE);
        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        when(logs.findFiltered(USER, null, null, null, "series", null, null,
                "HOME", "ALONE", null, null, false, PageRequest.of(0, 20))).thenReturn(List.of(log));
        when(logs.findFiltered(USER, null, null, null, "series", null, null,
                null, null, null, null, false, PageRequest.of(0, 20))).thenReturn(List.of(log));

        http.perform(get(API).header(HttpHeaders.AUTHORIZATION,
                                "Bearer " + token(RESOURCE, List.of("timeline.read"), currentExpiry(), true))
                        .queryParam("titleType", "series").queryParam("place", "HOME").queryParam("occasion", "ALONE"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{
                          "title":{"name":"Example series","type":"series","year":null,"posterUrl":null},
                          "status":"IN_PROGRESS","rating":null,"ott":null,"watchedAt":"2026-12-04",
                          "seasonNumber":2,"episodeNumber":4,"note":"private note fixture","place":"HOME","occasion":"ALONE"
                        }]
                        """, JsonCompareMode.STRICT));

        http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + legacyToken(List.of("timeline.read")))
                        .queryParam("titleType", "series").queryParam("place", "").queryParam("occasion", " "))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [{
                          "title":{"name":"Example series","type":"series","year":null,"posterUrl":null},
                          "status":"IN_PROGRESS","rating":null,"ott":null,"watchedAt":"2026-12-04",
                          "seasonNumber":2,"episodeNumber":4
                        }]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void optedInGrantWithAnInvalidFilterReceivesBadRequest() throws Exception {
        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        String token = token(RESOURCE, List.of("timeline.read"), currentExpiry(), true);
        http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).queryParam("place", "unlisted"))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"invalid_request\"}", JsonCompareMode.STRICT));
        verifyNoInteractions(logs);
    }

    @Test
    void missingExpiredWrongAudienceAndUnlinkedGrantsReturnTheSame401() throws Exception {
        String expired = token(RESOURCE, List.of("timeline.read"), Instant.now().minusSeconds(1).getEpochSecond());
        String wrongAudience = token("https://other.example/mcp", List.of("timeline.read"), currentExpiry());
        String linkedToken = legacyToken(List.of("timeline.read"));
        for (String value : List.of("", "Bearer " + expired, "Bearer " + wrongAudience, "Bearer " + linkedToken)) {
            http.perform(get(API).header(HttpHeaders.AUTHORIZATION, value).queryParam("place", "HOME"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
                    .andExpect(content().json("{\"error\":\"invalid_token\"}", JsonCompareMode.STRICT));
        }
        verifyNoInteractions(logs);
    }

    @Test
    void tokenWithNoReadGrantDoesNotQueryTimeline() throws Exception {
        when(auth.isActiveChatGptDevice(USER, DEVICE)).thenReturn(true);
        http.perform(get(API).header(HttpHeaders.AUTHORIZATION, "Bearer " + legacyToken(List.of()))
                        .queryParam("place", "HOME"))
                .andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"insufficient_scope\"}", JsonCompareMode.STRICT));
        verifyNoInteractions(logs);
    }

    @Test
    void koreanAndEnglishApprovalPagesDescribeBasicReadAndDisconnectLocation() throws Exception {
        String client = oauth.registerClient(new ChatGptClientRegistrationRequest(
                List.of(CALLBACK), "ChatGPT demo", null, null, null, null
        )).client_id();
        http.perform(get("/oauth/chatgpt/authorize")
                        .queryParam("client_id", client)
                        .queryParam("redirect_uri", CALLBACK)
                        .queryParam("response_type", "code")
                        .queryParam("code_challenge", "x".repeat(43))
                        .queryParam("code_challenge_method", "S256")
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "ko"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(result -> assertThat(HtmlUtils.htmlUnescape(result.getResponse().getContentAsString()))
                        .contains("작품명·연도·매체·표지, 상태·느낌·플랫폼·감상일",
                                "메모·장소·상황은 ottline에 남아요.", "연결된 기기"));
        http.perform(get("/oauth/chatgpt/authorize")
                        .queryParam("client_id", client)
                        .queryParam("redirect_uri", CALLBACK)
                        .queryParam("response_type", "code")
                        .queryParam("code_challenge", "x".repeat(43))
                        .queryParam("code_challenge_method", "S256")
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("the title, year, media type, cover, status, reaction, platform")))
                .andExpect(content().string(containsString("Notes, places, and occasions stay in ottline.")))
                .andExpect(content().string(containsString("Connected devices in My space")));
    }

    private String legacyToken(List<String> scopes) {
        return token(RESOURCE, scopes, currentExpiry());
    }

    private String token(String audience, List<String> scopes, long expiry) {
        return token(audience, scopes, expiry, false);
    }

    private String token(String audience, List<String> scopes, long expiry, boolean contextAllowed) {
        Map<String, Object> payload = new LinkedHashMap<>(Map.of(
                "type", "access", "iss", ISSUER, "aud", audience, "cid", "legacy-client-id",
                "uid", USER.toString(), "did", DEVICE.toString(), "scp", scopes,
                "sub", USER.toString(), "iat", expiry - 3600, "exp", expiry
        ));
        if (contextAllowed) payload.put("ctx", true);
        return tokens.sign(payload);
    }

    private static long currentExpiry() {
        return Instant.now().plusSeconds(3600).getEpochSecond();
    }
}
