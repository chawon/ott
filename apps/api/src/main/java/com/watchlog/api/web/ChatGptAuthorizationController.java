package com.watchlog.api.web;

import com.watchlog.api.service.ChatGptOAuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

import static com.watchlog.api.web.OAuthApproval.*;

@RestController
@RequestMapping("/oauth/chatgpt/authorize")
public class ChatGptAuthorizationController {
    private final ChatGptOAuthService oauthService;

    public ChatGptAuthorizationController(ChatGptOAuthService oauthService) {
        this.oauthService = oauthService;
    }

    @GetMapping("/prepare")
    public ResponseEntity<ApprovalContext> prepare(@RequestParam Map<String, String> parameters) {
        var request = OAuthApproval.read(parameters, oauthService);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ApprovalContext(request.client().clientName(), request.scopes(), oauthService.reviewAvailable()));
    }

    @PostMapping(value = "/decision", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> decide(
            @RequestParam Map<String, String> parameters,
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
        String code = switch (loginMethod) {
            case "code" -> checked("invalid_pairing_code", "pairing_code", () ->
                    oauthService.issueAuthorizationCode(request.client().clientId(), request.redirectUri(),
                            request.codeChallenge(), request.scopes(), request.resource(),
                            parameters.get("pairing_code"), null, null, userAgent));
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
                                null, username, password, userAgent));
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

    public record ApprovalContext(String clientName, List<String> scopes, boolean reviewAvailable) {}

    public record ApprovalError(String error, String reason, String field) {}
}
