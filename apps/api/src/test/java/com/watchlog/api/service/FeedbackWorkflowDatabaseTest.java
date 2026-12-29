package com.watchlog.api.service;

import com.sun.net.httpserver.HttpServer;
import com.watchlog.api.WatchlogApiApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FeedbackWorkflowDatabaseTest {
    private static final String THREADS = "/api/feedback/threads";
    private static final String ADMIN = "/internal/admin/feedback/threads";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Map<String, String> ADMIN_HEADERS = Map.of("X-Admin-Token", "synthetic-admin");
    private static final String SCHEMA = "feedback_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final List<String> sent = new CopyOnWriteArrayList<>();
    private static PostgreSQLContainer container;
    private static JdbcTemplate db;
    private static HttpServer receiver;
    private static ConfigurableApplicationContext app;
    private static String base;
    private static volatile int receiverStatus = 200;

    @BeforeAll
    static void start() throws Exception {
        String url = System.getenv("SYNC_TEST_JDBC_URL");
        String user = System.getenv().getOrDefault("SYNC_TEST_DB_USER", "watchlog");
        String password = "";
        if (url == null || url.isBlank()) {
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Requires Docker or disposable SYNC_TEST_JDBC_URL");
            container = new PostgreSQLContainer("postgres:16-alpine");
            container.start();
            url = container.getJdbcUrl();
            user = container.getUsername();
            password = container.getPassword();
        }
        db = new JdbcTemplate(new DriverManagerDataSource(url, user, password));
        db.execute("create schema " + SCHEMA);
        String jdbcUrl = url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA;
        receiver = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        receiver.createContext("/", exchange -> {
            try (exchange) {
                sent.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                int status = receiverStatus;
                if (status == 0) {
                    try {
                        Thread.sleep(5_500);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                    status = 503;
                }
                var body = (status == 200 ? "{\"ok\":true}" : "synthetic-sensitive-receiver-text")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        receiver.start();
        app = new SpringApplicationBuilder(WatchlogApiApplication.class).run(
                "--server.port=0", "--server.address=127.0.0.1", "--spring.profiles.active=isolated",
                "--spring.datasource.url=" + jdbcUrl, "--spring.datasource.username=" + user,
                "--spring.datasource.password=" + password, "--spring.jpa.hibernate.ddl-auto=validate",
                "--admin.feedback.token=synthetic-admin", "--notify.telegram.enabled=true",
                "--notify.telegram.bot-token=synthetic-private-token", "--notify.telegram.chat-id=synthetic-chat",
                "--notify.telegram.base-url=http://127.0.0.1:" + receiver.getAddress().getPort(),
                "--TELEGRAM_ADMIN_LINKS_ENABLED=false", "--report.schedule=-");
        base = "http://127.0.0.1:" + ((WebServerApplicationContext) app).getWebServer().getPort();
    }

    @AfterAll
    static void stop() {
        if (app != null) app.close();
        if (receiver != null) receiver.stop(0);
        if (db != null) db.execute("drop schema " + SCHEMA + " cascade");
        if (container != null) container.stop();
    }

    @Test
    void duplicateFollowUpAfterCloseRecoversTheCommittedMessageAndNeverReopensTheThread() throws Exception {
        var owner = register();
        var stranger = register();
        var key = UUID.randomUUID();
        var create = Map.of("category", "QUESTION", "subject", "합성 한국어 제목", "body", "first synthetic body",
                "clientThreadId", key, "clientPlatform", "web", "osFamily", "windows", "locale", "ko");
        int before = sent.size();
        var thread = send("POST", THREADS, owner, create, 200);
        var path = "/" + thread.get("id").asText();
        var readId = thread.get("messages").get(0).get("id").asText();
        assertThat(send("POST", THREADS, owner, create, 200).get("id")).isEqualTo(thread.get("id"));
        assertThat(send("POST", THREADS, owner, Map.of("category", "QUESTION", "body", "other body",
                "clientThreadId", key), 409).get("code").asText()).isEqualTo("feedback_idempotency_mismatch");
        var messageKey = UUID.randomUUID();
        var followUp = Map.of("clientMessageId", messageKey, "body", " follow-up synthetic body ");
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> send("POST", THREADS + path + "/messages", owner, followUp, 200));
            var second = executor.submit(() -> send("POST", THREADS + path + "/messages", owner, followUp, 200));
            assertThat(first.get().get("messages").size()).isEqualTo(2);
            assertThat(second.get().get("messages").size()).isEqualTo(2);
        }
        assertThat(send("POST", ADMIN + path + "/reply", ADMIN_HEADERS,
                Map.of("body", "synthetic admin draft", "closeAfterReply", true, "lastKnownMessageId", readId),
                409).get("code").asText()).isEqualTo("feedback_new_message_arrived");
        var current = send("GET", ADMIN + path, ADMIN_HEADERS, null, 200);
        assertThat(current.get("messages").size()).isEqualTo(2);
        var lastId = current.get("messages").get(1).get("id").asText();
        var closed = send("PATCH", ADMIN + path + "/status", ADMIN_HEADERS,
                Map.of("status", "CLOSED", "lastKnownMessageId", lastId), 200);
        var recovered = send("POST", THREADS + path + "/messages", owner, followUp, 200);
        assertThat(recovered).isEqualTo(closed);
        assertThat(recovered.get("status").asText()).isEqualTo("CLOSED");
        assertThat(recovered.get("closedAt").isNull()).isFalse();
        assertThat(send("POST", THREADS + path + "/messages", owner,
                Map.of("clientMessageId", messageKey, "body", "different body"), 409).get("code").asText())
                .isEqualTo("feedback_idempotency_mismatch");
        assertThat(send("POST", THREADS + path + "/messages", owner,
                Map.of("clientMessageId", UUID.randomUUID(), "body", "new body"), 409).get("code").asText())
                .isEqualTo("feedback_thread_closed");
        send("POST", THREADS + path + "/messages", stranger, followUp, 404);
        send("GET", THREADS + path, stranger, null, 404);
        assertThat(sent.subList(before, sent.size())).hasSize(2).allSatisfy(payload ->
                assertThat(payload).doesNotContain("합성 한국어 제목", "synthetic body", thread.get("id").asText(),
                        owner.get("X-User-Id").substring(0, 8), "reply_markup"));
        assertThat(send("PATCH", ADMIN + path + "/status", ADMIN_HEADERS,
                Map.of("status", "OPEN"), 200).get("closedAt").isNull()).isTrue();
        assertThat(send("POST", ADMIN + path + "/reply", ADMIN_HEADERS,
                Map.of("body", "legacy reply"), 200).get("status").asText()).isEqualTo("ANSWERED");
    }

    @Test
    void bothArrayEndpointsAndDirectLookupWorkAcrossFilteredPages() throws Exception {
        var owner = register();
        var first = send("POST", THREADS, owner, Map.of("category", "IDEA", "body", "Synthetic cursor 77%"), 200);
        send("POST", THREADS, owner, Map.of("category", "IDEA", "subject", "CURSOR 77%", "body", "second"), 200);
        var query = "/page?category=IDEA&status=OPEN&q=cursor%2077%25&limit=1";
        var page = send("GET", ADMIN + query, ADMIN_HEADERS, null, 200);
        assertThat(page.get("counts").get("all").asInt()).isEqualTo(2);
        assertThat(page.get("items").size()).isOne();
        var next = send("GET", ADMIN + query + "&cursor=" + page.get("nextCursor").asText(), ADMIN_HEADERS, null, 200);
        assertThat(next.get("items").get(0).get("id")).isEqualTo(first.get("id"));
        assertThat(next.get("nextCursor").isNull()).isTrue();
        send("GET", ADMIN + query + "&cursor=broken", ADMIN_HEADERS, null, 400);
        assertThat(send("GET", ADMIN + "?limit=1", ADMIN_HEADERS, null, 200).isArray()).isTrue();
        assertThat(send("GET", THREADS, owner, null, 200).isArray()).isTrue();
        assertThat(send("GET", ADMIN + "/" + first.get("id").asText(), ADMIN_HEADERS, null, 200)
                .get("clientPlatform").isNull()).isTrue();
    }

    @Test
    void configuredReceiverErrorsLeaveAllMessagesSavedWithoutRetry() throws Exception {
        var owner = register();
        int before = sent.size();
        try {
            for (int status : List.of(400, 503, 0)) {
                receiverStatus = status;
                var thread = send("POST", THREADS, owner, Map.of("category", "BUG", "body", "synthetic outage"), 200);
                var saved = send("GET", THREADS + "/" + thread.get("id").asText(), owner, null, 200);
                assertThat(saved.get("messages").size()).isOne();
            }
        } finally {
            receiverStatus = 200;
        }
        assertThat(sent.size()).isEqualTo(before + 3);
    }

    private static Map<String, String> register() throws Exception {
        var registered = send("POST", "/api/auth/register", Map.of(), Map.of(), 200);
        return Map.of("X-User-Id", registered.get("userId").asText(), "X-Device-Id", registered.get("deviceId").asText());
    }

    private static JsonNode send(String method, String path, Map<String, String> headers, Object body, int status)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)));
        headers.forEach(request::header);
        var response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(method + " " + path).isEqualTo(status);
        if (path.startsWith(THREADS) || path.startsWith(ADMIN)) {
            assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        }
        return JSON.readTree(response.body());
    }
}
