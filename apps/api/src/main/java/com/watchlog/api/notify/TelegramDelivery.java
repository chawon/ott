package com.watchlog.api.notify;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class TelegramDelivery {
    public enum Outcome {
        DISABLED, SENT, REJECTED, RECEIVER_ERROR, TIMEOUT, CONNECTION_FAILED, TRANSPORT_ERROR
    }

    private final RestClient client;
    private final TelegramProperties properties;

    public TelegramDelivery(@Qualifier("telegramRestClient") RestClient client, TelegramProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    public boolean isConfigured() {
        return properties.isConfigured();
    }

    public Outcome send(String message, Map<String, Object> options) {
        if (!isConfigured()) {
            return Outcome.DISABLED;
        }
        Map<String, Object> body = new LinkedHashMap<>(options);
        body.put("chat_id", properties.chatId());
        body.put("text", message);
        body.put("disable_web_page_preview", true);
        try {
            return client.post().uri("/bot{token}/sendMessage", properties.botToken())
                    .body(body)
                    .exchange((request, response) -> {
                        var status = response.getStatusCode();
                        if (status.is2xxSuccessful()) {
                            var acknowledgment = response.bodyTo(JsonNode.class);
                            if (acknowledgment == null || !acknowledgment.path("ok").isBoolean()) {
                                return Outcome.TRANSPORT_ERROR;
                            }
                            return acknowledgment.path("ok").asBoolean() ? Outcome.SENT : Outcome.REJECTED;
                        }
                        if (status.is5xxServerError()) return Outcome.RECEIVER_ERROR;
                        return Outcome.REJECTED;
                    });
        } catch (ResourceAccessException exception) {
            // The HTTP exception can contain the bot token and the receiver's response.
            // Report only bounded outcomes to every caller.
            for (Throwable cause = exception.getCause(); cause != null; cause = cause.getCause()) {
                if (cause instanceof HttpConnectTimeoutException || cause instanceof ConnectException) {
                    return Outcome.CONNECTION_FAILED;
                }
                if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                    return Outcome.TIMEOUT;
                }
            }
            return Outcome.TRANSPORT_ERROR;
        } catch (RuntimeException exception) {
            return Outcome.TRANSPORT_ERROR;
        }
    }
}
