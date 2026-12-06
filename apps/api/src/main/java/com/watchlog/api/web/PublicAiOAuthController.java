package com.watchlog.api.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.watchlog.api.chatgpt.PublicAiProperties;
import com.watchlog.api.dto.AuthRegisterResponse;
import com.watchlog.api.dto.ChatGptClientRegistrationRequest;
import com.watchlog.api.service.PublicAiOAuthService;
import com.watchlog.api.service.PublicAiOnboardingService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.watchlog.api.web.OAuthApproval.InvalidApproval;
import static com.watchlog.api.web.OAuthApproval.checked;
import static com.watchlog.api.web.OAuthApproval.redirect;
import static com.watchlog.api.web.OAuthApproval.required;

@RestController
@RequestMapping("/oauth/ai")
public class PublicAiOAuthController {
    private static final String USER_ID = "X-User-Id";
    private static final String DEVICE_ID = "X-Device-Id";
    private final PublicAiOAuthService oauth;
    private final PublicAiOnboardingService onboarding;
    private final PublicAiProperties properties;

    public PublicAiOAuthController(PublicAiOAuthService oauth, PublicAiOnboardingService onboarding,
                                   PublicAiProperties properties) {
        this.oauth = oauth;
        this.onboarding = onboarding;
        this.properties = properties;
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    public Map<String, Object> metadata() {
        String issuer = properties.issuer();
        return Map.of(
                "issuer", issuer,
                "authorization_endpoint", issuer + "/authorize",
                "token_endpoint", issuer + "/token",
                "registration_endpoint", issuer + "/register",
                "response_types_supported", List.of("code"),
                "grant_types_supported", PublicAiOAuthService.GRANT_TYPES,
                "token_endpoint_auth_methods_supported", List.of("none"),
                "code_challenge_methods_supported", List.of("S256"),
                "scopes_supported", oauth.authorization().supportedScopes(),
                "protected_resources", List.of(properties.resource())
        );
    }

    @PostMapping(value = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> register(@RequestBody ChatGptClientRegistrationRequest registration) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                    .body(oauth.register(registration));
        } catch (IllegalArgumentException invalid) {
            return error(HttpStatus.BAD_REQUEST, "invalid_client_metadata");
        }
    }

    @GetMapping("/authorize/prepare")
    public ResponseEntity<ApprovalContext> prepare(
            @RequestParam Map<String, String> parameters,
            @RequestHeader(value = USER_ID, required = false) String userId,
            @RequestHeader(value = DEVICE_ID, required = false) String deviceId
    ) {
        var request = OAuthApproval.read(parameters, oauth.authorization());
        Browser browser = new Browser("unavailable", null);
        if (userId != null || deviceId != null) {
            var session = BrowserSession.parse(userId, deviceId);
            browser = new Browser("active", onboarding.browserRecordCount(session.userId(), session.deviceId()));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApprovalContext(request.client().clientName(), request.scopes(), browser));
    }

    @PostMapping(value = "/authorize/decision", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> decide(
            @RequestParam Map<String, String> parameters,
            @RequestHeader(value = USER_ID, required = false) String userId,
            @RequestHeader(value = DEVICE_ID, required = false) String deviceId,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent
    ) {
        var request = OAuthApproval.read(parameters, oauth.authorization());
        String decision = required(parameters, "decision");
        if ("deny".equals(decision)) return redirect(request, "error", "access_denied");
        if (!"approve".equals(decision)) throw new InvalidApproval("invalid_decision", "decision");

        var grant = new PublicAiOAuthService.Authorization(request.client().clientId(), request.redirectUri(),
                request.codeChallenge(), request.scopes(), request.resource());
        boolean contextAllowed = "true".equals(parameters.get("include_context"));
        String code = switch (parameters.getOrDefault("login_method", "code")) {
            case "browser" -> {
                var session = BrowserSession.parse(userId, deviceId);
                yield oauth.approveBrowser(grant, session.userId(), session.deviceId(), userAgent, contextAllowed);
            }
            case "code" -> checked("invalid_pairing_code", "pairing_code", () ->
                    oauth.approveCode(grant, parameters.get("pairing_code"), userAgent, contextAllowed));
            default -> throw new InvalidApproval("invalid_login_method", "login_method");
        };
        return redirect(request, "code", code);
    }

    @PostMapping(value = "/onboarding", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthRegisterResponse> begin(
            @RequestBody OnboardingRequest input,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language
    ) {
        OAuthApproval.read(input.authorization() == null ? Map.of() : input.authorization(), oauth.authorization());
        if (key == null || !key.matches("[A-Za-z0-9_-]{43}")) {
            throw new InvalidApproval("invalid_onboarding_key", "Idempotency-Key");
        }
        var registration = checked("invalid_snapshot", "snapshot", () ->
                onboarding.start(key, input.mode(), input.snapshot(), userAgent, language));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(registration);
    }

    @PostMapping(value = "/token", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<?> token(@RequestParam MultiValueMap<String, String> form) {
        String grant = form.getFirst("grant_type");
        if (grant == null || !PublicAiOAuthService.GRANT_TYPES.contains(grant)) {
            return error(HttpStatus.BAD_REQUEST, "unsupported_grant_type");
        }
        try {
            String client = form.getFirst("client_id");
            String resource = form.getFirst("resource");
            var token = "authorization_code".equals(grant)
                    ? oauth.exchange(client, form.getFirst("code"), form.getFirst("code_verifier"),
                            form.getFirst("redirect_uri"), resource)
                    : oauth.refresh(client, form.getFirst("refresh_token"), resource, form.getFirst("scope"));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token);
        } catch (IllegalArgumentException invalid) {
            return error(HttpStatus.BAD_REQUEST, "invalid_grant");
        }
    }

    @ExceptionHandler(InvalidApproval.class)
    ResponseEntity<ChatGptAuthorizationController.ApprovalError> invalidApproval(InvalidApproval error) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(new ChatGptAuthorizationController.ApprovalError("invalid_request", error.reason, error.field));
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> invalidDevice(ResponseStatusException error) {
        if (error.getStatusCode().value() != HttpStatus.UNAUTHORIZED.value()) throw error;
        return error(HttpStatus.UNAUTHORIZED, "invalid_device");
    }

    @ExceptionHandler({PublicAiOnboardingService.OnboardingConflict.class, DataIntegrityViolationException.class,
            ConstraintViolationException.class})
    ResponseEntity<Map<String, String>> onboardingConflict() {
        return error(HttpStatus.CONFLICT, "onboarding_conflict");
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("error", code));
    }

    private record BrowserSession(UUID userId, UUID deviceId) {
        static BrowserSession parse(String userId, String deviceId) {
            try {
                if (userId != null && deviceId != null) {
                    return new BrowserSession(UUID.fromString(userId), UUID.fromString(deviceId));
                }
            } catch (IllegalArgumentException invalid) {
                // Treat malformed and missing browser credentials the same way.
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Active device is required");
        }
    }

    public record Browser(String status, @JsonInclude(JsonInclude.Include.NON_NULL) Long recordCount) {}
    public record ApprovalContext(String clientName, List<String> scopes, Browser browser) {}
    public record OnboardingRequest(Map<String, String> authorization, String mode, PublicAiOnboardingService.Snapshot snapshot) {}
}
