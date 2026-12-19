package com.watchlog.api.web;

import com.watchlog.api.chatgpt.ChatGptProperties;
import com.watchlog.api.dto.AuthPairResponse;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.repo.ChatGptAuthorizationCodeRepository;
import com.watchlog.api.service.AccountWriteLock;
import com.watchlog.api.service.AuthService;
import com.watchlog.api.service.ChatGptOAuthService;
import com.watchlog.api.service.ChatGptTokenService;
import com.watchlog.api.service.PublicAiOnboardingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.LinkedMultiValueMap;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChatGptAuthorizationControllerTest {
    private static final String BASE = "/oauth/chatgpt/authorize";
    private static final String CALLBACK = "https://client.example/callback?source=review%2Fdemo";
    private static final String RESOURCE = "https://ottline.example/chatgpt/mcp";
    private static final String USER_AGENT = "synthetic-review";
    private static final String STATE = "trace + & state";

    private final ChatGptAuthorizationCodeRepository codes = mock(ChatGptAuthorizationCodeRepository.class);
    private final AuthService auth = mock(AuthService.class);
    private final ChatGptProperties properties = new ChatGptProperties();
    private ChatGptOAuthService oauth;
    private MockMvc mvc;
    private String clientId;

    @BeforeEach
    void setup() {
        properties.setAppSecret("test-app-key");
        properties.setOauthIssuer("https://ottline.example/chatgpt/oauth");
        properties.setResourceServerUrl(RESOURCE);
        properties.setReviewUsername("synthetic-reviewer");
        properties.setReviewPassword("synthetic-review-password");
        properties.setReviewPairingCode("TEST224X");
        oauth = new ChatGptOAuthService(properties, codes, new ChatGptTokenService(properties), auth,
                mock(AccountWriteLock.class), mock(JdbcClient.class));
        mvc = MockMvcBuilders.standaloneSetup(new ChatGptAuthorizationController(oauth, mock(PublicAiOnboardingService.class))).build();
        clientId = register(CALLBACK);
    }

    @Test
    void prepareReturnsOnlyPresentationContextWithoutPairing() throws Exception {
        mvc.perform(baseRequest(get(BASE + "/prepare"), oauthParams()))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(content().json("""
                        {"clientName":"ChatGPT demo","scopes":["timeline.read"],"reviewAvailable":true,
                         "browser":{"status":"unavailable"}}
                        """, JsonCompareMode.STRICT));
        verifyNoInteractions(auth, codes);
    }

    @ParameterizedTest
    @CsvSource({
            "client_id,          invalid,                                    invalid_client",
            "redirect_uri,       https://client.example/other,               invalid_redirect_uri",
            "response_type,      token,                                      invalid_response_type",
            "code_challenge_method, plain,                                   invalid_pkce",
            "code_challenge,     bad,                                        invalid_pkce",
            "scope,              timeline.write,                             invalid_scope",
            "resource,           https://other.example/mcp,                   invalid_resource"
    })
    void bothEndpointsRejectInvalidOAuthFieldsWithoutRedirect(String field, String badValue, String reason) throws Exception {
        var params = oauthParams();
        params.set(field, badValue);
        var prepare = mvc.perform(baseRequest(get(BASE + "/prepare"), params));
        prepare.andExpect(status().isBadRequest()).andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.reason").value(reason)).andExpect(jsonPath("$.field").value(field));

        params.add("decision", "deny");
        mvc.perform(decision(params)).andExpect(status().isBadRequest()).andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(jsonPath("$.reason").value(reason)).andExpect(jsonPath("$.field").value(field));
        verifyNoInteractions(auth, codes);
    }

    @Test
    void denialPreservesRegisteredCallbackQueryAndExactState() throws Exception {
        var params = oauthParams();
        params.add("decision", "deny");
        mvc.perform(decision(params)).andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        CALLBACK + "&error=access_denied&state=trace+%2B+%26+state"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));
        verifyNoInteractions(auth, codes);
    }

    @ParameterizedTest
    @CsvSource({"code", "review"})
    void bothLoginMethodsIssueAnAuthorizationCodeOnlyAfterApproval(String method) throws Exception {
        var params = oauthParams();
        params.add("decision", "approve");
        params.add("login_method", method);
        if ("review".equals(method)) {
            params.add("review_username", properties.getReviewUsername());
            params.add("review_password", properties.getReviewPassword());
        } else {
            params.add("pairing_code", properties.getReviewPairingCode());
        }

        when(auth.pairAiWithCode(properties.getReviewPairingCode(), clientId, USER_AGENT, true))
                .thenReturn(new AuthPairResponse(UUID.randomUUID(), UUID.randomUUID(), properties.getReviewPairingCode()));
        String location = mvc.perform(decision(params)).andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, startsWith(CALLBACK + "&code=")))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).endsWith("&state=trace+%2B+%26+state");
        verify(codes).save(any());
    }

    @Test
    void wrongRecordCodeAndReviewerCredentialsAreDistinctStructuredErrors() throws Exception {
        var params = oauthParams();
        params.add("decision", "approve");
        params.add("pairing_code", "BAD-CODE");
        when(auth.pairAiWithCode("BAD-CODE", clientId, USER_AGENT, true))
                .thenThrow(new IllegalArgumentException("Invalid pairing code"));
        mvc.perform(decision(params)).andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(content().json("""
                        {"error":"invalid_request","reason":"invalid_pairing_code","field":"pairing_code"}
                        """, JsonCompareMode.STRICT));

        params.add("login_method", "review");
        params.add("review_username", "bad-reviewer");
        params.add("review_password", "bad-password");
        mvc.perform(decision(params)).andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.LOCATION))
                .andExpect(content().json("""
                        {"error":"invalid_request","reason":"invalid_review_credentials","field":"review_credentials"}
                        """, JsonCompareMode.STRICT));
        verifyNoInteractions(codes);
    }

    @Test
    void callbackHttpIsLimitedToExplicitLoopbackDevelopmentConfiguration() {
        assertThatIllegalArgumentException().isThrownBy(() -> register("http://127.0.0.1:4444/callback"));
        properties.setAllowLoopbackHttpRedirects(true);
        assertThatIllegalArgumentException().isThrownBy(() -> register("http://127.0.0.1:4444/callback"));
        properties.setOauthIssuer("http://localhost:3000/chatgpt/oauth");
        properties.setResourceServerUrl("http://localhost:3000/chatgpt/mcp");

        String redirect = "http://127.0.0.1:4444/callback";
        assertThat(oauth.verifyClient(register(redirect), redirect).redirectUris()).containsExactly(redirect);
        assertThatIllegalArgumentException().isThrownBy(() -> register("http://client.example/callback"));
        assertThatIllegalArgumentException().isThrownBy(() -> register("https://client.example/callback#fragment"));
    }

    private String register(String callback) {
        return oauth.registerClient(new ChatGptClientRegistrationRequest(
                List.of(callback), "ChatGPT demo", null, null, null, null)).client_id();
    }

    private LinkedMultiValueMap<String, String> oauthParams() {
        var params = new LinkedMultiValueMap<String, String>();
        params.add("client_id", clientId);
        params.add("redirect_uri", CALLBACK);
        params.add("response_type", "code");
        params.add("code_challenge", "x".repeat(43));
        params.add("code_challenge_method", "S256");
        params.add("scope", "timeline.read");
        params.add("resource", RESOURCE);
        params.add("state", STATE);
        return params;
    }

    private static MockHttpServletRequestBuilder decision(LinkedMultiValueMap<String, String> params) {
        return baseRequest(post(BASE + "/decision").contentType(MediaType.APPLICATION_FORM_URLENCODED), params);
    }

    private static MockHttpServletRequestBuilder baseRequest(
            MockHttpServletRequestBuilder request, LinkedMultiValueMap<String, String> params
    ) {
        return request.params(params).header(HttpHeaders.USER_AGENT, USER_AGENT);
    }
}
