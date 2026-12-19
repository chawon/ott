package com.watchlog.api.web;

import com.watchlog.api.dto.AuthRegisterResponse;
import com.watchlog.api.service.ChatGptOAuthService;
import com.watchlog.api.service.PublicAiOnboardingService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import static com.watchlog.api.web.OAuthApproval.*;

@RestController
@RequestMapping("/oauth/chatgpt/authorize")
public class ChatGptAuthorizationController {
    private static final String USER_ID = "X-User-Id";
    private static final String DEVICE_ID = "X-Device-Id";
    private final ChatGptOAuthService oauthService;
    private final PublicAiOnboardingService onboarding;

    public ChatGptAuthorizationController(ChatGptOAuthService oauthService, PublicAiOnboardingService onboarding) {
        this.oauthService = oauthService;
        this.onboarding = onboarding;
    }

    @GetMapping("/prepare")
    public ResponseEntity<ApprovalContext> prepare(
            @RequestParam Map<String, String> parameters,
            @RequestHeader(value = USER_ID, required = false) String userId,
            @RequestHeader(value = DEVICE_ID, required = false) String deviceId
    ) {
        var request = OAuthApproval.read(parameters, oauthService);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApprovalContext(request.client().clientName(), request.scopes(), oauthService.reviewAvailable(),
                        browser(userId, deviceId, onboarding)));
    }

    @PostMapping(value = "/onboarding", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthRegisterResponse> start(
            @RequestBody OnboardingRequest input,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language
    ) {
        var request = OAuthApproval.read(input.authorization() == null ? Map.of() : input.authorization(), oauthService);
        requireOnboardingKey(key);
        var registration = checked("invalid_snapshot", "snapshot", () -> onboarding.startForChatGpt(
                request.client().clientId(), key, input.mode(), input.snapshot(), userAgent, language));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(registration);
    }

    @PostMapping(value = "/decision", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> decide(
            @RequestParam Map<String, String> parameters,
            @RequestHeader(value = USER_ID, required = false) String userId,
            @RequestHeader(value = DEVICE_ID, required = false) String deviceId,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent
    ) {
        var request = OAuthApproval.read(parameters, oauthService);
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
            case "browser" -> {
                var session = BrowserSession.parse(userId, deviceId);
                yield oauthService.issueBrowserAuthorizationCode(request.client().clientId(), request.redirectUri(),
                        request.codeChallenge(), request.scopes(), request.resource(),
                        session.userId(), session.deviceId(), userAgent, contextAllowed);
            }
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

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> invalidDevice(ResponseStatusException error) {
        if (error.getStatusCode().value() != HttpStatus.UNAUTHORIZED.value()) throw error;
        return noStoreError(HttpStatus.UNAUTHORIZED, "invalid_device");
    }

    @ExceptionHandler({PublicAiOnboardingService.OnboardingConflict.class, DataIntegrityViolationException.class,
            ConstraintViolationException.class})
    ResponseEntity<Map<String, String>> onboardingConflict() {
        return noStoreError(HttpStatus.CONFLICT, "onboarding_conflict");
    }

    public record ApprovalContext(String clientName, List<String> scopes, boolean reviewAvailable, Browser browser) {}

    public record ApprovalError(String error, String reason, String field) {}
}
