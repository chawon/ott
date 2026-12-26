package com.watchlog.api.service;

import com.watchlog.api.domain.FeedbackCategory;
import com.watchlog.api.domain.FeedbackEnvironment;
import com.watchlog.api.notify.TelegramDelivery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.net.URI;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FeedbackTelegramNotifier {
    private static final Logger log = LoggerFactory.getLogger(FeedbackTelegramNotifier.class);
    private static final DateTimeFormatter KST_TIME = DateTimeFormatter.ofPattern("MM/dd HH:mm")
            .withZone(ZoneId.of("Asia/Seoul"));

    private final TelegramDelivery delivery;
    private final URI adminOrigin;

    public FeedbackTelegramNotifier(TelegramDelivery delivery,
                                    @Value("${TELEGRAM_ADMIN_LINKS_ENABLED:false}") boolean linksEnabled,
                                    @Value("${TELEGRAM_ADMIN_BASE_URL:}") String adminBaseUrl) {
        this.delivery = delivery;
        this.adminOrigin = linksEnabled ? httpsOrigin(adminBaseUrl) : null;
        if (linksEnabled && adminOrigin == null) {
            log.warn("Telegram feedback link disabled because the admin origin is invalid");
        }
    }

    @TransactionalEventListener
    public void notifyUserMessage(Notice notice) {
        var outcome = delivery.send(body(notice), button(notice.threadId()));
        if (outcome != TelegramDelivery.Outcome.SENT && outcome != TelegramDelivery.Outcome.DISABLED) {
            log.warn("Telegram feedback notification failed ({})", outcome);
        }
    }

    private static String body(Notice notice) {
        String category = switch (notice.category()) {
            case BUG -> "버그";
            case QUESTION -> "질문";
            case IDEA -> "제안";
            case OTHER -> "기타";
        };
        return String.join("\n",
                notice.followUp() ? "추가 문의 도착" : "새 문의 도착",
                "[" + category + "] · " + KST_TIME.format(notice.receivedAt()) + " KST",
                notice.environment().label(),
                "미답변 문의 " + notice.openThreads() + "건");
    }

    private Map<String, Object> button(UUID threadId) {
        if (adminOrigin == null) {
            return Map.of();
        }
        var link = adminOrigin.resolve("/admin/feedback?thread=" + threadId);
        return Map.of("reply_markup", Map.of("inline_keyboard",
                List.of(List.of(Map.of("text", "인증 후 문의 열기", "url", link.toString())))));
    }

    private static URI httpsOrigin(String value) {
        try {
            URI origin = URI.create(value.strip());
            if ("https".equalsIgnoreCase(origin.getScheme()) && origin.getHost() != null
                    && origin.getUserInfo() == null && origin.getQuery() == null && origin.getFragment() == null
                    && (origin.getPath().isEmpty() || origin.getPath().equals("/"))) {
                return origin;
            }
        } catch (IllegalArgumentException ignored) {
            // Configuration may contain private content, so report only that it could not be used.
        }
        return null;
    }

    record Notice(UUID threadId, FeedbackCategory category, FeedbackEnvironment environment,
                  OffsetDateTime receivedAt, long openThreads, boolean followUp) {}
}
