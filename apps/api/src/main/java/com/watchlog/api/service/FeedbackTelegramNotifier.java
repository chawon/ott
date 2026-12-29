package com.watchlog.api.service;

import com.watchlog.api.domain.FeedbackCategory;
import com.watchlog.api.domain.FeedbackEnvironment;
import com.watchlog.api.notify.TelegramAdminLinks;
import com.watchlog.api.notify.TelegramDelivery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

@Service
public class FeedbackTelegramNotifier {
    private static final Logger log = LoggerFactory.getLogger(FeedbackTelegramNotifier.class);
    private static final DateTimeFormatter KST_TIME = DateTimeFormatter.ofPattern("MM/dd HH:mm")
            .withZone(ZoneId.of("Asia/Seoul"));

    private final TelegramDelivery delivery;
    private final TelegramAdminLinks links;

    public FeedbackTelegramNotifier(TelegramDelivery delivery, TelegramAdminLinks links) {
        this.delivery = delivery;
        this.links = links;
    }

    @TransactionalEventListener
    public void notifyUserMessage(Notice notice) {
        var outcome = delivery.send(body(notice), links.feedback(notice.threadId()));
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

    record Notice(UUID threadId, FeedbackCategory category, FeedbackEnvironment environment,
                  OffsetDateTime receivedAt, long openThreads, boolean followUp) {}
}
