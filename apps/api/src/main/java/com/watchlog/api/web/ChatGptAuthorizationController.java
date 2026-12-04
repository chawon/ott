package com.watchlog.api.web;

import com.watchlog.api.service.ChatGptOAuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

@RestController
@RequestMapping("/oauth/chatgpt/authorize")
public class ChatGptAuthorizationController {
    private final ChatGptOAuthService oauthService;

    public ChatGptAuthorizationController(ChatGptOAuthService oauthService) {
        this.oauthService = oauthService;
    }

    @GetMapping("/prepare")
    public ResponseEntity<ApprovalContext> prepare(@RequestParam Map<String, String> parameters) {
        var request = readRequest(parameters);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApprovalContext(request.client().clientName(), request.scopes(), oauthService.reviewAvailable()));
    }

    @PostMapping(value = "/decision", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> decide(
            @RequestParam Map<String, String> parameters,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent
    ) {
        var request = readRequest(parameters);
        String decision = required(parameters, "decision");
        if ("deny".equals(decision)) {
            return redirect(request, "error", "access_denied");
        }
        if (!"approve".equals(decision)) {
            throw new InvalidApproval("invalid_decision", "decision");
        }

        String loginMethod = parameters.getOrDefault("login_method", "code");
        boolean contextAllowed = "true".equals(parameters.get("include_context"));
        String code = switch (loginMethod) {
            case "code" -> checked("invalid_pairing_code", "pairing_code", () ->
                    oauthService.issueAuthorizationCode(request.client().clientId(), request.redirectUri(),
                            request.codeChallenge(), request.scopes(), request.resource(),
                            parameters.get("pairing_code"), null, null, userAgent, contextAllowed));
            case "review" -> {
                String username = parameters.get("review_username");
                String password = parameters.get("review_password");
                if (!oauthService.reviewAvailable() || username == null || username.isBlank()
                        || password == null || password.isBlank()) {
                    throw new InvalidApproval("invalid_review_credentials", "review_credentials");
                }
                yield checked("invalid_review_credentials", "review_credentials", () ->
                        oauthService.issueAuthorizationCode(request.client().clientId(), request.redirectUri(),
                                request.codeChallenge(), request.scopes(), request.resource(),
                                null, username, password, userAgent, contextAllowed));
            }
            default -> throw new InvalidApproval("invalid_login_method", "login_method");
        };
        return redirect(request, "code", code);
    }

    @ExceptionHandler(InvalidApproval.class)
    ResponseEntity<ApprovalError> invalidApproval(InvalidApproval error) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(new ApprovalError("invalid_request", error.reason, error.field));
    }

    private AuthorizationRequest readRequest(Map<String, String> parameters) {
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
        return new AuthorizationRequest(client, redirectUri, codeChallenge, scopes, resource, parameters.get("state"));
    }

    private static String required(Map<String, String> parameters, String field) {
        String value = parameters.get(field);
        if (value == null || value.isBlank()) throw new InvalidApproval("missing_parameter", field);
        return value;
    }

    private static <T> T checked(String reason, String field, Supplier<T> operation) {
        try {
            return operation.get();
        } catch (IllegalArgumentException invalid) {
            throw new InvalidApproval(reason, field);
        }
    }

    private static ResponseEntity<Void> redirect(AuthorizationRequest request, String key, String value) {
        String separator = request.redirectUri().contains("?") ? "&" : "?";
        String location = request.redirectUri() + separator + key + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8);
        if (request.state() != null) {
            location += "&state=" + URLEncoder.encode(request.state(), StandardCharsets.UTF_8);
        }
        return ResponseEntity.status(HttpStatus.SEE_OTHER).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.LOCATION, location).build();
    }

    private record AuthorizationRequest(
            ChatGptOAuthService.RegisteredClient client, String redirectUri, String codeChallenge,
            List<String> scopes, String resource, String state
    ) {}

    public record ApprovalContext(String clientName, List<String> scopes, boolean reviewAvailable) {}

    public record ApprovalError(String error, String reason, String field) {}

    private static final class InvalidApproval extends RuntimeException {
        private final String reason;
        private final String field;

        private InvalidApproval(String reason, String field) {
            this.reason = reason;
            this.field = field;
        }
    }
}
