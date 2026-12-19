package com.watchlog.api.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.watchlog.api.service.ChatGptOAuthService;
import com.watchlog.api.service.PublicAiOnboardingService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

record OAuthApproval(
        ChatGptOAuthService.RegisteredClient client, String redirectUri, String codeChallenge,
        List<String> scopes, String resource, String state
) {
    static OAuthApproval read(Map<String, String> parameters, ChatGptOAuthService oauthService) {
        String clientId = required(parameters, "client_id");
        String redirectUri = required(parameters, "redirect_uri");
        String responseType = required(parameters, "response_type");
        String codeChallenge = required(parameters, "code_challenge");
        String challengeMethod = required(parameters, "code_challenge_method");
        if (!"code".equals(responseType)) {
            throw new InvalidApproval("invalid_response_type", "response_type");
        }
        if (!"S256".equals(challengeMethod)) {
            throw new InvalidApproval("invalid_pkce", "code_challenge_method");
        }

        var client = checked("invalid_client", "client_id", () -> oauthService.verifyClient(clientId));
        try {
            oauthService.verifyRedirectUri(client, redirectUri);
        } catch (IllegalArgumentException invalidRedirect) {
            throw new InvalidApproval("invalid_redirect_uri", "redirect_uri");
        }
        try {
            oauthService.verifyCodeChallenge(codeChallenge);
        } catch (IllegalArgumentException invalidChallenge) {
            throw new InvalidApproval("invalid_pkce", "code_challenge");
        }
        List<String> scopes = checked("invalid_scope", "scope", () -> oauthService.requestedScopes(parameters.get("scope")));
        String resource = checked("invalid_resource", "resource", () -> oauthService.verifyResource(parameters.get("resource")));
        return new OAuthApproval(client, redirectUri, codeChallenge, scopes, resource, parameters.get("state"));
    }

    static String required(Map<String, String> parameters, String field) {
        String value = parameters.get(field);
        if (value == null || value.isBlank()) throw new InvalidApproval("missing_parameter", field);
        return value;
    }

    static <T> T checked(String reason, String field, Supplier<T> operation) {
        try {
            return operation.get();
        } catch (IllegalArgumentException invalid) {
            throw new InvalidApproval(reason, field);
        }
    }

    static ResponseEntity<Void> redirect(OAuthApproval request, String key, String value) {
        String separator = request.redirectUri().contains("?") ? "&" : "?";
        String location = request.redirectUri() + separator + key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
        if (request.state() != null) {
            location += "&state=" + URLEncoder.encode(request.state(), StandardCharsets.UTF_8);
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.LOCATION, location).build();
    }

    static Browser browser(String userId, String deviceId, PublicAiOnboardingService onboarding) {
        if (userId == null && deviceId == null) return new Browser("unavailable", null);
        var session = BrowserSession.parse(userId, deviceId);
        return new Browser("active", onboarding.browserRecordCount(session.userId(), session.deviceId()));
    }

    static void requireOnboardingKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9_-]{43}")) {
            throw new InvalidApproval("invalid_onboarding_key", "Idempotency-Key");
        }
    }

    static ResponseEntity<Map<String, String>> noStoreError(HttpStatus status, String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("error", code));
    }

    record Browser(String status, @JsonInclude(JsonInclude.Include.NON_NULL) Long recordCount) {}

    record BrowserSession(UUID userId, UUID deviceId) {
        static BrowserSession parse(String userId, String deviceId) {
            try {
                if (userId != null && deviceId != null) {
                    return new BrowserSession(UUID.fromString(userId), UUID.fromString(deviceId));
                }
            } catch (IllegalArgumentException invalid) {
                // Missing and malformed browser credentials share the unauthorized response.
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Active device is required");
        }
    }

    record OnboardingRequest(Map<String, String> authorization, String mode, PublicAiOnboardingService.Snapshot snapshot) {}

    static final class InvalidApproval extends RuntimeException {
        final String reason;
        final String field;

        InvalidApproval(String reason, String field) {
            this.reason = reason;
            this.field = field;
        }
    }
}
