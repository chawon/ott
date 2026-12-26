package com.watchlog.api.service;

import com.watchlog.api.domain.*;
import com.watchlog.api.dto.*;
import com.watchlog.api.notify.TelegramDelivery;
import com.watchlog.api.notify.TelegramProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeneralTelegramDeliveryTest {
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://telegram.invalid");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestClient client = builder.build();
    private final TelegramProperties properties = new TelegramProperties(true, "test-token", "test-chat",
            "https://telegram.invalid", "ottline-test");
    private final TelegramDelivery delivery = new TelegramDelivery(client, properties);

    @Test
    void feedbackNotificationStillUsesTheGeneralSendMessageClient() {
        UUID threadId = UUID.randomUUID();
        server.expect(requestTo("https://telegram.invalid/bottest-token/sendMessage"))
                .andExpect(method(HttpMethod.POST)).andExpect(jsonPath("$.chat_id").value("test-chat"))
                .andExpect(jsonPath("$.text").value(containsString("새 문의 도착\n[질문] · 11/22 09:00 KST")))
                .andExpect(jsonPath("$.text").value(containsString("환경 미상\n미답변 문의 2건")))
                .andExpect(jsonPath("$.text").value(not(containsString(threadId.toString()))))
                .andExpect(jsonPath("$.reply_markup").doesNotExist())
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        new FeedbackTelegramNotifier(delivery, false, "https://admin.example")
                .notifyUserMessage(notice(threadId, false));

        server.verify();
    }

    @Test
    void followUpOnlyLinksToTheConfiguredHttpsAdminOrigin() {
        UUID threadId = UUID.randomUUID();
        server.expect(requestTo("https://telegram.invalid/bottest-token/sendMessage"))
                .andExpect(jsonPath("$.text").value(containsString("추가 문의 도착")))
                .andExpect(jsonPath("$.reply_markup.inline_keyboard[0][0].url")
                        .value("https://admin.example/admin/feedback?thread=" + threadId))
                .andRespond(withSuccess());
        new FeedbackTelegramNotifier(delivery, true, "https://admin.example/").notifyUserMessage(notice(threadId, true));
        server.verify();
    }

    @Test
    void receiverFailuresAreBoundedOutcomesWithoutRetries() {
        String target = "https://telegram.invalid/bottest-token/sendMessage";
        server.expect(requestTo(target)).andRespond(withBadRequest().body("receiver-private-body"));
        server.expect(requestTo(target)).andRespond(withServerError().body("receiver-private-body"));
        server.expect(requestTo(target)).andRespond(withException(new SocketTimeoutException("private-address")));
        assertThat(delivery.send("private-message", Map.of())).isEqualTo(TelegramDelivery.Outcome.REJECTED);
        assertThat(delivery.send("private-message", Map.of())).isEqualTo(TelegramDelivery.Outcome.RECEIVER_ERROR);
        assertThat(delivery.send("private-message", Map.of())).isEqualTo(TelegramDelivery.Outcome.TIMEOUT);
        server.verify();
    }

    @Test
    void dailyReportStillUsesTheGeneralSendMessageClient() {
        server.expect(requestTo("https://telegram.invalid/bottest-token/sendMessage"))
                .andExpect(method(HttpMethod.POST)).andExpect(jsonPath("$.chat_id").value("test-chat"))
                .andExpect(jsonPath("$.parse_mode").value("HTML"))
                .andExpect(jsonPath("$.text").value(containsString("2026-11-21")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        var report = new DailyReportDto("2026-11-21", OffsetDateTime.parse("2026-11-22T09:00:00+09:00"),
                new DailyReportDto.CloudflareStatsDto(10, 2, 3, null),
                new DailyReportDto.Ga4StatsDto(2, 2, 3, 0, null),
                new DailyReportDto.InternalStatsDto(2, 1, 1, 1, 1, 1, 1,
                        new AdminActivityWindowDto(2, 2, 2, 2), new AdminReachSummaryDto(1, 1, 1, 1, 1)),
                new DailyReportDto.K8sStatusDto(List.of(), null));

        new DailyReportService(null, null, null, null, null, delivery).sendTelegram(report);

        server.verify();
    }

    private FeedbackTelegramNotifier.Notice notice(UUID threadId, boolean followUp) {
        return new FeedbackTelegramNotifier.Notice(threadId, FeedbackCategory.QUESTION,
                FeedbackEnvironment.from(null, null, null, null), OffsetDateTime.parse("2026-11-22T00:00:00Z"),
                2, followUp);
    }
}
