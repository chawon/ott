package com.watchlog.api.service;

import com.watchlog.api.chatgpt.ChatGptProperties;
import com.watchlog.api.domain.ChatGptAuthorizationCodeEntity;
import com.watchlog.api.dto.AuthPairResponse;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.dto.ChatGptClientRegistrationResponse;
import com.watchlog.api.dto.ChatGptTokenResponse;
import com.watchlog.api.repo.ChatGptAuthorizationCodeRepository;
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

    private static final List<String> SUPPORTED_SCOPES = List.of(ChatGptTokenService.TIMELINE_READ_SCOPE);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern PKCE_CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final Pattern PKCE_VERIFIER = Pattern.compile("[A-Za-z0-9._~-]{43,128}");
    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1");

    private final ChatGptProperties properties;
    private final ChatGptAuthorizationCodeRepository authorizationCodeRepository;
    private final ChatGptTokenService tokenService;
    private final AuthService authService;

    public ChatGptOAuthService(
            ChatGptProperties properties,
            ChatGptAuthorizationCodeRepository authorizationCodeRepository,
            ChatGptTokenService tokenService,
            AuthService authService
    ) {
        this.properties = properties;
        this.authorizationCodeRepository = authorizationCodeRepository;
        this.tokenService = tokenService;
        this.authService = authService;
    }

    public ChatGptClientRegistrationResponse registerClient(ChatGptClientRegistrationRequest request) {
        return registerClient(request, null);
    }

    ChatGptClientRegistrationResponse registerClient(ChatGptClientRegistrationRequest request, String registrationId) {
        List<String> redirectUris = sanitizeRedirectUris(request.redirect_uris());
        long issuedAt = System.currentTimeMillis() / 1000;

        Map<String, Object> client = new LinkedHashMap<>(Map.of(
                "type", "client",
                "redirect_uris", redirectUris,
                "client_name", request.client_name() == null ? "ottline ChatGPT client" : request.client_name(),
                "iat", issuedAt,
                "exp", issuedAt + (60L * 60 * 24 * 365 * 5)
        ));
        if (registrationId != null) client.put("jti", registrationId);
        String clientId = tokenService.sign(client);

        return new ChatGptClientRegistrationResponse(
                redirectUris,
                request.client_name() == null ? "ottline ChatGPT client" : request.client_name(),
                "none",
                List.of("authorization_code"),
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
            String userAgent
    ) {
        return storeAuthorizationCode(clientId, redirectUri, codeChallenge, scopes, resource,
                () -> authService.pair(resolvePairingCode(pairingCode, reviewUsername, reviewPassword), null, userAgent),
                false);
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
        var grant = consumeAuthorizationCode(clientId, code, codeVerifier, redirectUri, resource);
        return issueAccessToken(clientId, grant.audience(), grant.userId(), grant.deviceId(), grant.scopes(),
                grant.contextAllowed(), null);
    }

    AuthorizationGrant consumeAuthorizationCode(
            String clientId, String code, String codeVerifier, String redirectUri, String resource
    ) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("code is required");
        }
        if (codeVerifier == null || !PKCE_VERIFIER.matcher(codeVerifier).matches()) {
            throw new IllegalArgumentException("Invalid PKCE code_verifier");
        }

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

    ChatGptTokenResponse issueAccessToken(
            String clientId, String audience, UUID userId, UUID deviceId, List<String> scopes,
            boolean contextAllowed, String tokenId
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
        if (tokenId != null) {
            access.put("jti", tokenId);
        }
        String accessToken = tokenService.sign(access);

        return new ChatGptTokenResponse(
                accessToken,
                "Bearer",
                properties.getAccessTokenTtlSeconds(),
                String.join(" ", scopes)
        );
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
        return pairingCode.trim();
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

    record AuthorizationGrant(String audience, UUID userId, UUID deviceId, List<String> scopes,
                              boolean contextAllowed) {}
}
