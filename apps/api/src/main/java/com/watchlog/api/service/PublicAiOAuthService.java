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
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class PublicAiOAuthService {
    public static final List<String> GRANT_TYPES = List.of("authorization_code", "refresh_token");
    private static final String SIGNING_CONTEXT = "ottline:public-ai:v1";

    private final PublicAiProperties properties;
    private final ChatGptOAuthService oauth;
    private final ChatGptTokenService tokens;
    private final AuthService auth;
    private final AccountWriteLock writeLock;
    private final JdbcClient jdbc;

    public PublicAiOAuthService(PublicAiProperties properties, ChatGptProperties chatGpt,
                                ChatGptAuthorizationCodeRepository authorizationCodes, AuthService auth,
                                AccountWriteLock writeLock, JdbcClient jdbc) {
        this.properties = properties;
        this.auth = auth;
        this.writeLock = writeLock;
        this.jdbc = jdbc;
        var settings = new ChatGptProperties();
        settings.setAppSecret(signingKey(chatGpt.getAppSecret()));
        settings.setOauthIssuer(properties.issuer());
        settings.setResourceServerUrl(properties.resource());
        settings.setAllowLoopbackHttpRedirects(properties.allowLoopbackHttpRedirects());
        settings.setAuthorizationCodeTtlSeconds(chatGpt.getAuthorizationCodeTtlSeconds());
        settings.setAccessTokenTtlSeconds(properties.accessTokenTtlSeconds());
        tokens = new ChatGptTokenService(settings);
        oauth = new ChatGptOAuthService(settings, authorizationCodes, tokens, auth);
    }

    public ChatGptOAuthService authorization() {
        return oauth;
    }

    public ChatGptClientRegistrationResponse register(ChatGptClientRegistrationRequest request) {
        if (request.token_endpoint_auth_method() != null && !"none".equals(request.token_endpoint_auth_method())) {
            throw new IllegalArgumentException("Unsupported token endpoint authentication");
        }
        var client = oauth.registerClient(new ChatGptClientRegistrationRequest(
                request.redirect_uris(), request.client_name() == null ? "ottline AI client" : request.client_name(),
                "none", request.grant_types(), request.response_types(), request.scope()),
                ChatGptOAuthService.randomToken());
        return new ChatGptClientRegistrationResponse(client.redirect_uris(), client.client_name(), "none",
                GRANT_TYPES, client.response_types(), client.scope(), client.client_id(), client.client_id_issued_at());
    }

    @Transactional
    public String approveBrowser(Authorization approval, UUID userId, UUID deviceId, String userAgent,
                                 boolean contextAllowed) {
        return oauth.storeAuthorizationCode(approval.clientId(), approval.redirectUri(), approval.challenge(),
                approval.scopes(), approval.resource(),
                () -> auth.connectAiFromBrowser(userId, deviceId, approval.clientId(), userAgent), contextAllowed);
    }

    @Transactional
    public String approveCode(Authorization approval, String pairingCode, String userAgent, boolean contextAllowed) {
        return oauth.storeAuthorizationCode(approval.clientId(), approval.redirectUri(), approval.challenge(),
                approval.scopes(), approval.resource(),
                () -> auth.pairAiWithCode(pairingCode, approval.clientId(), userAgent), contextAllowed);
    }

    @Transactional
    public TokenResponse exchange(String clientId, String code, String verifier, String redirectUri, String resource) {
        oauth.verifyClient(clientId, redirectUri);
        var grant = oauth.consumeAuthorizationCode(clientId, code, verifier, redirectUri, resource);
        writeLock.acquire(grant.userId());
        requireActiveDevice(grant.userId(), grant.deviceId());
        var response = oauth.issueAccessToken(clientId, grant.audience(), grant.userId(), grant.deviceId(),
                grant.scopes(), grant.contextAllowed(), ChatGptOAuthService.randomToken());
        return withRefreshToken(response, grant.userId(), grant.deviceId(), clientId, grant.contextAllowed(),
                OffsetDateTime.now().plusSeconds(properties.refreshTokenTtlSeconds()));
    }

    @Transactional
    public TokenResponse refresh(String clientId, String refreshToken, String resource, String requestedScope) {
        oauth.verifyClient(clientId);
        String audience = oauth.verifyResource(resource);
        if (refreshToken == null || !refreshToken.matches("[A-Za-z0-9_-]{43}")) {
            throw invalidGrant();
        }
        String hash = tokenHash(refreshToken);
        var grant = jdbc.sql("""
                        select user_id, device_id, client_id, scope, context_allowed, expires_at
                        from public_ai_refresh_tokens where token_hash = :hash
                        """).param("hash", hash)
                .query((rs, row) -> new RefreshGrant(rs.getObject("user_id", UUID.class),
                        rs.getObject("device_id", UUID.class), rs.getString("client_id"), rs.getString("scope"),
                        rs.getBoolean("context_allowed"), rs.getObject("expires_at", OffsetDateTime.class)))
                .optional().orElseThrow(PublicAiOAuthService::invalidGrant);
        if (!grant.clientId().equals(clientId)
                || (requestedScope != null && !requestedScope.isBlank() && !grant.scope().equals(requestedScope))) {
            throw invalidGrant();
        }
        writeLock.acquire(grant.userId());
        requireActiveDevice(grant.userId(), grant.deviceId());
        int removed = jdbc.sql("""
                        delete from public_ai_refresh_tokens where token_hash = :hash and expires_at > :now
                        """).param("hash", hash).param("now", OffsetDateTime.now()).update();
        if (removed != 1) throw invalidGrant();
        var response = oauth.issueAccessToken(clientId, audience, grant.userId(), grant.deviceId(),
                oauth.requestedScopes(grant.scope()), grant.contextAllowed(), ChatGptOAuthService.randomToken());
        return withRefreshToken(response, grant.userId(), grant.deviceId(), clientId,
                grant.contextAllowed(), grant.expiresAt());
    }

    public ChatGptTokenService.AccessGrant verifyAccessToken(String token) {
        return tokens.verifyAccessToken(token);
    }

    private TokenResponse withRefreshToken(ChatGptTokenResponse access, UUID userId, UUID deviceId, String clientId,
                                           boolean contextAllowed, OffsetDateTime expiresAt) {
        String refresh = ChatGptOAuthService.randomToken();
        jdbc.sql("""
                insert into public_ai_refresh_tokens
                    (token_hash, user_id, device_id, client_id, scope, context_allowed, expires_at)
                values (:hash, :user, :device, :client, :scope, :context, :expires)
                """)
                .param("hash", tokenHash(refresh)).param("user", userId).param("device", deviceId)
                .param("client", clientId).param("scope", access.scope()).param("context", contextAllowed)
                .param("expires", expiresAt).update();
        return new TokenResponse(access.access_token(), access.token_type(), access.expires_in(), refresh, access.scope());
    }

    private void requireActiveDevice(UUID userId, UUID deviceId) {
        if (!auth.isActiveChatGptDevice(userId, deviceId)) throw invalidGrant();
    }

    private static String tokenHash(String value) {
        return HexFormat.of().formatHex(ChatGptOAuthService.sha256(value));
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

    public record TokenResponse(String access_token, String token_type, long expires_in, String refresh_token,
                                String scope) {}

    private record RefreshGrant(UUID userId, UUID deviceId, String clientId, String scope, boolean contextAllowed,
                                OffsetDateTime expiresAt) {}

    private static IllegalArgumentException invalidGrant() {
        return new IllegalArgumentException("Invalid public AI grant");
    }
}
