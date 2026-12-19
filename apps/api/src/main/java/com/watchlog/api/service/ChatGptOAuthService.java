package com.watchlog.api.service;

import com.watchlog.api.chatgpt.ChatGptProperties;
import com.watchlog.api.domain.ChatGptAuthorizationCodeEntity;
import com.watchlog.api.dto.AuthPairResponse;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.dto.ChatGptClientRegistrationResponse;
import com.watchlog.api.dto.ChatGptTokenResponse;
import com.watchlog.api.repo.ChatGptAuthorizationCodeRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Service
public class ChatGptOAuthService {

    public static final List<String> GRANT_TYPES = List.of("authorization_code", "refresh_token");
    private static final List<String> SUPPORTED_SCOPES = List.of(ChatGptTokenService.TIMELINE_READ_SCOPE);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern PKCE_CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern PKCE_VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1");
    // The original ChatGPT approval could create several devices for one client.
    private static final boolean RETAIN_LEGACY_DEVICES = true;

    private final ChatGptProperties properties;
    private final ChatGptAuthorizationCodeRepository authorizationCodeRepository;
    private final ChatGptTokenService tokenService;
    private final AuthService authService;
    private final AccountWriteLock writeLock;
    private final JdbcClient jdbc;

    public ChatGptOAuthService(
            ChatGptProperties properties,
            ChatGptAuthorizationCodeRepository authorizationCodeRepository,
            ChatGptTokenService tokenService,
            AuthService authService,
            AccountWriteLock writeLock,
            JdbcClient jdbc
    ) {
        this.properties = properties;
        this.authorizationCodeRepository = authorizationCodeRepository;
        this.tokenService = tokenService;
        this.authService = authService;
        this.writeLock = writeLock;
        this.jdbc = jdbc;
    }

    public ChatGptClientRegistrationResponse registerClient(ChatGptClientRegistrationRequest request) {
        List<String> redirectUris = sanitizeRedirectUris(request.redirect_uris());
        long issuedAt = System.currentTimeMillis() / 1000;

        Map<String, Object> client = new LinkedHashMap<>(Map.of(
                "type", "client",
                "redirect_uris", redirectUris,
                "client_name", request.client_name() == null ? "ottline ChatGPT client" : request.client_name(),
                "iat", issuedAt,
                "exp", issuedAt + (60L * 60 * 24 * 365 * 5)
        ));
        client.put("jti", randomToken());
        String clientId = tokenService.sign(client);

        return new ChatGptClientRegistrationResponse(
                redirectUris,
                request.client_name() == null ? "ottline ChatGPT client" : request.client_name(),
                "none",
                GRANT_TYPES,
                List.of("code"),
                String.join(" ", SUPPORTED_SCOPES),
                clientId,
                issuedAt
        );
    }

    public RegisteredClient verifyClient(String clientId, String redirectUri) {
        RegisteredClient client = verifyClient(clientId);
        verifyRedirectUri(client, redirectUri);
        return client;
    }

    public RegisteredClient verifyClient(String clientId) {
        Map<String, Object> payload = tokenService.verify(clientId);
        if (!"client".equals(payload.get("type"))) {
            throw new IllegalArgumentException("Invalid client type");
        }
        if (!(payload.get("redirect_uris") instanceof List<?> uris) || uris.isEmpty()
                || uris.stream().anyMatch(uri -> !(uri instanceof String))) {
            throw new IllegalArgumentException("Client has no redirect URIs");
        }
        return new RegisteredClient(
                clientId,
                uris.stream().map(String.class::cast).toList(),
                Objects.toString(payload.get("client_name"), "ottline ChatGPT client")
        );
    }

    public void verifyRedirectUri(RegisteredClient client, String redirectUri) {
        if (redirectUri == null || redirectUri.isBlank()) {
            throw new IllegalArgumentException("redirect_uri is required");
        }
        if (!client.redirectUris().contains(redirectUri)) {
            throw new IllegalArgumentException("redirect_uri is not registered");
        }
        requireSecureRedirectUri(redirectUri);
    }

    public void verifyCodeChallenge(String codeChallenge) {
        if (codeChallenge == null || !PKCE_CHALLENGE.matcher(codeChallenge).matches()) {
            throw new IllegalArgumentException("Invalid S256 code challenge");
        }
    }

    public List<String> requestedScopes(String scope) {
        return normalizeScopes(splitScopes(scope));
    }

    public String verifyResource(String resource) {
        String canonical = properties.getResourceServerUrl();
        if (resource != null && !resource.isBlank() && !canonical.equals(resource)) {
            throw new IllegalArgumentException("Invalid OAuth resource");
        }
        return canonical;
    }

    public boolean reviewAvailable() {
        return hasText(properties.getReviewUsername()) && hasText(properties.getReviewPassword())
                && hasText(properties.getReviewPairingCode());
    }

    @Transactional
    public String issueAuthorizationCode(
            String clientId,
            String redirectUri,
            String codeChallenge,
            List<String> scopes,
            String resource,
            String pairingCode,
            String reviewUsername,
            String reviewPassword,
            String userAgent,
            boolean contextAllowed
    ) {
        String code = resolvePairingCode(pairingCode, reviewUsername, reviewPassword);
        return storeAuthorizationCode(clientId, redirectUri, codeChallenge, scopes, resource,
                () -> authService.pairAiWithCode(code, clientId, userAgent, RETAIN_LEGACY_DEVICES), contextAllowed);
    }

    @Transactional
    public String issueBrowserAuthorizationCode(
            String clientId, String redirectUri, String codeChallenge, List<String> scopes, String resource,
            UUID userId, UUID deviceId, String userAgent, boolean contextAllowed
    ) {
        return storeAuthorizationCode(clientId, redirectUri, codeChallenge, scopes, resource,
                () -> authService.connectAiFromBrowser(userId, deviceId, clientId, userAgent, RETAIN_LEGACY_DEVICES),
                contextAllowed);
    }

    String storeAuthorizationCode(
            String clientId, String redirectUri, String codeChallenge, List<String> scopes, String resource,
            Supplier<AuthPairResponse> authorizeDevice, boolean contextAllowed
    ) {
        verifyCodeChallenge(codeChallenge);
        String audience = verifyResource(resource);
        List<String> grantedScopes = normalizeScopes(scopes);
        AuthPairResponse auth = authorizeDevice.get();

        String code = randomToken();
        authorizationCodeRepository.save(
                new ChatGptAuthorizationCodeEntity(
                        code,
                        clientId,
                        redirectUri,
                        codeChallenge,
                        String.join(" ", grantedScopes),
                        audience,
                        auth.userId(),
                        auth.deviceId(),
                        contextAllowed,
                        OffsetDateTime.now().plusSeconds(properties.getAuthorizationCodeTtlSeconds())
                )
        );

        return code;
    }

    @Transactional
    public ChatGptTokenResponse exchangeAuthorizationCode(
            String clientId,
            String code,
            String codeVerifier,
            String redirectUri,
            String resource
    ) {
        verifyClient(clientId, redirectUri);
        var grant = consumeAuthorizationCode(clientId, code, codeVerifier, redirectUri, resource);
        return issueTokenPair(clientId, grant.audience(), grant.userId(), grant.deviceId(), grant.scopes(),
                grant.contextAllowed(), OffsetDateTime.now().plusSeconds(properties.getRefreshTokenTtlSeconds()));
    }

    @Transactional
    public ChatGptTokenResponse refreshAccessToken(String clientId, String refreshToken, String resource,
                                                   String requestedScope) {
        verifyClient(clientId);
        String audience = verifyResource(resource);
        if (refreshToken == null || !refreshToken.matches("[A-Za-z0-9_-]{43}")) throw invalidRefreshGrant();

        // Both issuers use this table. The signed client ID namespaces a grant to its issuing connector.
        String hash = refreshTokenHash(refreshToken);
        var grant = jdbc.sql("""
                        select user_id, device_id, scope, context_allowed, expires_at
                        from public_ai_refresh_tokens where token_hash = :hash and client_id = :client
                        """).param("hash", hash).param("client", clientId)
                .query((rs, row) -> new RefreshGrant(rs.getObject("user_id", UUID.class),
                        rs.getObject("device_id", UUID.class), rs.getString("scope"),
                        rs.getBoolean("context_allowed"), rs.getObject("expires_at", OffsetDateTime.class)))
                .optional().orElseThrow(ChatGptOAuthService::invalidRefreshGrant);
        if (hasText(requestedScope) && !grant.scope().equals(requestedScope)) throw invalidRefreshGrant();

        writeLock.acquire(grant.userId());
        if (!authService.isActiveChatGptDevice(grant.userId(), grant.deviceId())) throw invalidRefreshGrant();
        int removed = jdbc.sql("""
                        delete from public_ai_refresh_tokens
                        where token_hash = :hash and client_id = :client and expires_at > :now
                        """).param("hash", hash).param("client", clientId).param("now", OffsetDateTime.now()).update();
        if (removed != 1) throw invalidRefreshGrant();
        return issueTokenPair(clientId, audience, grant.userId(), grant.deviceId(), requestedScopes(grant.scope()),
                grant.contextAllowed(), grant.expiresAt());
    }

    private AuthorizationGrant consumeAuthorizationCode(
            String clientId, String code, String codeVerifier, String redirectUri, String resource
    ) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code is required");
        }
        if (codeVerifier == null || !PKCE_VERIFIER.matcher(codeVerifier).matches()) {
            throw new IllegalArgumentException("Invalid PKCE code_verifier");
        }

        UUID userId = authorizationCodeRepository.findUserIdForClient(code, clientId)
                .orElseThrow(() -> new IllegalArgumentException("Invalid authorization code"));
        // Device revocation holds the same account lock before cascading to authorization codes.
        writeLock.acquire(userId);
        ChatGptAuthorizationCodeEntity entity = authorizationCodeRepository.findForUpdateByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("Invalid authorization code"));
        if (entity.getUsedAt() != null) {
            throw new IllegalArgumentException("Authorization code has already been used");
        }
        if (entity.isExpired()) {
            throw new IllegalArgumentException("Authorization code has expired");
        }
        if (!Objects.equals(entity.getClientId(), clientId)) {
            throw new IllegalArgumentException("client_id does not match authorization code");
        }
        if (!Objects.equals(entity.getRedirectUri(), redirectUri)) {
            throw new IllegalArgumentException("redirect_uri does not match authorization code");
        }
        if (!Objects.equals(entity.getCodeChallenge(), toCodeChallenge(codeVerifier))) {
            throw new IllegalArgumentException("code_verifier does not match code_challenge");
        }
        String audience = verifyResource(entity.getResource());
        if (hasText(resource) && !Objects.equals(audience, resource)) {
            throw new IllegalArgumentException("resource does not match authorization code");
        }

        if (!authService.isActiveChatGptDevice(entity.getUserId(), entity.getDeviceId())) {
            throw new IllegalArgumentException("Invalid authorization code");
        }
        entity.markUsed();

        return new AuthorizationGrant(audience, entity.getUserId(), entity.getDeviceId(),
                splitScopes(entity.getScopes()), entity.isContextAllowed());
    }

    private ChatGptTokenResponse issueTokenPair(
            String clientId, String audience, UUID userId, UUID deviceId, List<String> scopes,
            boolean contextAllowed, OffsetDateTime refreshExpiry
    ) {
        long issuedAt = System.currentTimeMillis() / 1000;
        long expiresAt = issuedAt + properties.getAccessTokenTtlSeconds();
        Map<String, Object> access = new LinkedHashMap<>(Map.of(
                "type", "access",
                "iss", properties.getOauthIssuer(),
                "aud", audience,
                "cid", clientId,
                "uid", userId.toString(),
                "did", deviceId.toString(),
                "scp", scopes,
                "sub", userId.toString(),
                "iat", issuedAt,
                "exp", expiresAt
        ));
        if (contextAllowed) {
            access.put("ctx", true);
        }
        access.put("jti", randomToken());
        String accessToken = tokenService.sign(access);

        String refreshToken = randomToken();
        String scope = String.join(" ", scopes);
        jdbc.sql("""
                insert into public_ai_refresh_tokens
                    (token_hash, user_id, device_id, client_id, scope, context_allowed, expires_at)
                values (:hash, :user, :device, :client, :scope, :context, :expires)
                """).param("hash", refreshTokenHash(refreshToken)).param("user", userId).param("device", deviceId)
                .param("client", clientId).param("scope", scope).param("context", contextAllowed)
                .param("expires", refreshExpiry).update();
        return new ChatGptTokenResponse(accessToken, "Bearer", properties.getAccessTokenTtlSeconds(), scope, refreshToken);
    }

    public List<String> supportedScopes() {
        return SUPPORTED_SCOPES;
    }

    private List<String> sanitizeRedirectUris(List<String> redirectUris) {
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new IllegalArgumentException("redirect_uris is required");
        }
        List<String> sanitized = new ArrayList<>();
        for (String redirectUri : redirectUris) {
            if (redirectUri == null || redirectUri.isBlank()) {
                throw new IllegalArgumentException("redirect_uri cannot be blank");
            }
            requireSecureRedirectUri(redirectUri);
            sanitized.add(redirectUri);
        }
        return sanitized;
    }

    private void requireSecureRedirectUri(String redirectUri) {
        URI uri;
        try {
            uri = URI.create(redirectUri);
        } catch (IllegalArgumentException invalidUri) {
            throw new IllegalArgumentException("Invalid redirect_uri");
        }
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid redirect_uri");
        }
        if ("https".equalsIgnoreCase(uri.getScheme())) return;
        if ("http".equalsIgnoreCase(uri.getScheme()) && properties.isAllowLoopbackHttpRedirects()
                && isLoopback(URI.create(properties.getOauthIssuer()))
                && isLoopback(URI.create(properties.getResourceServerUrl()))
                && isLoopback(uri)) {
            return;
        }
        throw new IllegalArgumentException("redirect_uri must use HTTPS");
    }

    private static boolean isLoopback(URI uri) {
        return uri.getHost() != null && LOOPBACK_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private String resolvePairingCode(String pairingCode, String reviewUsername, String reviewPassword) {
        if (reviewUsername != null && !reviewUsername.isBlank() && reviewPassword != null && !reviewPassword.isBlank()) {
            if (!reviewUsername.equals(properties.getReviewUsername()) || !reviewPassword.equals(properties.getReviewPassword())) {
                throw new IllegalArgumentException("Invalid review credentials");
            }
            if (properties.getReviewPairingCode() == null || properties.getReviewPairingCode().isBlank()) {
                throw new IllegalArgumentException("Review pairing code is not configured");
            }
            return properties.getReviewPairingCode();
        }
        if (pairingCode == null || pairingCode.isBlank()) {
            throw new IllegalArgumentException("Pairing code is required");
        }
        return pairingCode.strip().toUpperCase(Locale.ROOT);
    }

    private List<String> normalizeScopes(List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return SUPPORTED_SCOPES;
        }
        List<String> normalized = scopes.stream()
                .filter(scope -> scope != null && !scope.isBlank())
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return SUPPORTED_SCOPES;
        }
        for (String scope : normalized) {
            if (!SUPPORTED_SCOPES.contains(scope)) {
                throw new IllegalArgumentException("Unsupported scope: " + scope);
            }
        }
        return normalized;
    }

    private List<String> splitScopes(String value) {
        if (value == null || value.isBlank()) {
            return SUPPORTED_SCOPES;
        }
        return Arrays.stream(value.split(" "))
                .filter(scope -> !scope.isBlank())
                .toList();
    }

    static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String toCodeChallenge(String verifier) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sha256(verifier));
    }

    static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public record RegisteredClient(
            String clientId,
            List<String> redirectUris,
            String clientName
    ) {}

    private static String refreshTokenHash(String token) {
        return HexFormat.of().formatHex(sha256(token));
    }

    private static IllegalArgumentException invalidRefreshGrant() {
        return new IllegalArgumentException("Invalid refresh grant");
    }

    private record AuthorizationGrant(String audience, UUID userId, UUID deviceId, List<String> scopes,
                                      boolean contextAllowed) {}

    private record RefreshGrant(UUID userId, UUID deviceId, String scope, boolean contextAllowed,
                                OffsetDateTime expiresAt) {}
}
