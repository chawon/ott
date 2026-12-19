package com.watchlog.api.service;

import com.watchlog.api.chatgpt.ChatGptProperties;
import com.watchlog.api.chatgpt.PublicAiProperties;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.dto.ChatGptClientRegistrationResponse;
import com.watchlog.api.dto.ChatGptTokenResponse;
import com.watchlog.api.repo.ChatGptAuthorizationCodeRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class PublicAiOAuthService {
    private static final String SIGNING_CONTEXT = "ottline:public-ai:v1";

    private final ChatGptOAuthService oauth;
    private final ChatGptTokenService tokens;
    private final AuthService auth;

    public PublicAiOAuthService(PublicAiProperties properties, ChatGptProperties chatGpt,
                                ChatGptAuthorizationCodeRepository authorizationCodes, AuthService auth,
                                AccountWriteLock writeLock, JdbcClient jdbc) {
        this.auth = auth;
        var settings = new ChatGptProperties();
        settings.setAppSecret(signingKey(chatGpt.getAppSecret()));
        settings.setOauthIssuer(properties.issuer());
        settings.setResourceServerUrl(properties.resource());
        settings.setAllowLoopbackHttpRedirects(properties.allowLoopbackHttpRedirects());
        settings.setAuthorizationCodeTtlSeconds(chatGpt.getAuthorizationCodeTtlSeconds());
        settings.setAccessTokenTtlSeconds(properties.accessTokenTtlSeconds());
        settings.setRefreshTokenTtlSeconds(properties.refreshTokenTtlSeconds());
        tokens = new ChatGptTokenService(settings);
        oauth = new ChatGptOAuthService(settings, authorizationCodes, tokens, auth, writeLock, jdbc);
    }

    public ChatGptOAuthService authorization() {
        return oauth;
    }

    public ChatGptClientRegistrationResponse register(ChatGptClientRegistrationRequest request) {
        if (request.token_endpoint_auth_method() != null && !"none".equals(request.token_endpoint_auth_method())) {
            throw new IllegalArgumentException("Unsupported token endpoint authentication");
        }
        return oauth.registerClient(new ChatGptClientRegistrationRequest(
                request.redirect_uris(), request.client_name() == null ? "ottline AI client" : request.client_name(),
                "none", request.grant_types(), request.response_types(), request.scope()));
    }

    @Transactional
    public String approveBrowser(Authorization approval, UUID userId, UUID deviceId, String userAgent,
                                 boolean contextAllowed) {
        return oauth.storeAuthorizationCode(approval.clientId(), approval.redirectUri(), approval.challenge(),
                approval.scopes(), approval.resource(),
                () -> auth.connectAiFromBrowser(userId, deviceId, approval.clientId(), userAgent, false), contextAllowed);
    }

    @Transactional
    public String approveCode(Authorization approval, String pairingCode, String userAgent, boolean contextAllowed) {
        return oauth.storeAuthorizationCode(approval.clientId(), approval.redirectUri(), approval.challenge(),
                approval.scopes(), approval.resource(),
                () -> auth.pairAiWithCode(pairingCode, approval.clientId(), userAgent, false), contextAllowed);
    }

    @Transactional
    public ChatGptTokenResponse exchange(String clientId, String code, String verifier, String redirectUri, String resource) {
        return oauth.exchangeAuthorizationCode(clientId, code, verifier, redirectUri, resource);
    }

    @Transactional
    public ChatGptTokenResponse refresh(String clientId, String refreshToken, String resource, String requestedScope) {
        return oauth.refreshAccessToken(clientId, refreshToken, resource, requestedScope);
    }

    public ChatGptTokenService.AccessGrant verifyAccessToken(String token) {
        return tokens.verifyAccessToken(token);
    }

    private static String signingKey(String secret) {
        if (secret == null || secret.isBlank()) return "";
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(SIGNING_CONTEXT.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not derive public AI signing key", e);
        }
    }

    public record Authorization(String clientId, String redirectUri, String challenge, List<String> scopes,
                                String resource) {}
}
