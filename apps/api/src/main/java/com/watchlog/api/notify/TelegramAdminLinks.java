package com.watchlog.api.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class TelegramAdminLinks {
    private static final Logger log = LoggerFactory.getLogger(TelegramAdminLinks.class);

    private final URI origin;

    public TelegramAdminLinks(@Value("${TELEGRAM_ADMIN_LINKS_ENABLED:false}") boolean enabled,
                              @Value("${TELEGRAM_ADMIN_BASE_URL:}") String baseUrl) {
        origin = enabled ? httpsOrigin(baseUrl) : null;
        if (enabled && origin == null) log.warn("Telegram admin links disabled because the admin origin is invalid");
    }

    public Map<String, Object> daily(LocalDate date) {
        return keyboard(List.of(new Button("📊 어드민 개요", "/admin?date=" + date),
                new Button("🚀 출시 판정 보드", "/admin/analytics?days=14&end=" + date.plusDays(1)),
                new Button("📬 문의함", "/admin/feedback")));
    }

    public Map<String, Object> weekly(LocalDate end) {
        return keyboard(List.of(new Button("🚀 14·28일 출시 판정 보드", "/admin/analytics?days=28&end=" + end),
                new Button("📊 어드민 개요", "/admin?date=" + end.minusDays(1))));
    }

    public Map<String, Object> feedback(UUID threadId) {
        return keyboard(List.of(new Button("📬 인증 후 문의 열기", "/admin/feedback?thread=" + threadId)));
    }

    private Map<String, Object> keyboard(List<Button> buttons) {
        if (origin == null) return Map.of();
        var rows = buttons.stream()
                .map(button -> List.of(Map.of("text", button.label(), "url", origin.resolve(button.path()).toString())))
                .toList();
        return Map.of("reply_markup", Map.of("inline_keyboard", rows));
    }

    private static URI httpsOrigin(String value) {
        try {
            var candidate = URI.create(value.strip());
            if ("https".equalsIgnoreCase(candidate.getScheme()) && candidate.getHost() != null
                    && candidate.getUserInfo() == null && candidate.getQuery() == null && candidate.getFragment() == null
                    && (candidate.getPath().isEmpty() || candidate.getPath().equals("/"))) {
                return candidate;
            }
        } catch (IllegalArgumentException ignored) {
            // Keep invalid origin values out of logs.
        }
        return null;
    }

    private record Button(String label, String path) {}
}
