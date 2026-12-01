package com.watchlog.api.service;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import com.watchlog.api.dto.AndroidNotificationDeviceBindRequest;
import com.watchlog.api.dto.AndroidReminderNextRequest;
import com.watchlog.api.repo.WatchLogRepository;
import com.watchlog.api.web.AndroidNotificationController;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AndroidReminderDeliveryDatabaseTest {
    private static final String SCHEMA = "android_reminder_test_" + UUID.randomUUID().toString().replace("-", "");
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-12-09T00:15:00+09:00");

    private static PostgreSQLContainer container;
    private static DriverManagerDataSource admin;
    private static JdbcTemplate jdbc;

    private final UUID user = UUID.randomUUID();
    private final String token = UUID.randomUUID().toString();
    private final WatchLogRepository logs = mock(WatchLogRepository.class);
    private final AndroidReminderNextRequest request = new AndroidReminderNextRequest(
            token, "Asia/Seoul", "en", true, "2.0.7", 31
    );

    @BeforeAll
    static void openDatabase() {
        String url = System.getenv("ANDROID_REMINDER_TEST_JDBC_URL");
        if (url == null || url.isBlank()) {
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(),
                    "Requires Docker or a disposable ANDROID_REMINDER_TEST_JDBC_URL");
            container = new PostgreSQLContainer("postgres:16-alpine");
            container.start();
            admin = new DriverManagerDataSource(container.getJdbcUrl(), container.getUsername(), container.getPassword());
        } else {
            admin = new DriverManagerDataSource(url,
                    System.getenv().getOrDefault("ANDROID_REMINDER_TEST_DB_USER", "watchlog"),
                    System.getenv().getOrDefault("ANDROID_REMINDER_TEST_DB_PASSWORD", ""));
        }

        Flyway.configure().dataSource(admin).schemas(SCHEMA).defaultSchema(SCHEMA).load().migrate();
        var dataSource = new DriverManagerDataSource(admin.getUrl(), admin.getUsername(), admin.getPassword());
        var properties = new Properties();
        properties.setProperty("currentSchema", SCHEMA);
        dataSource.setConnectionProperties(properties);
        jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo(SCHEMA);
    }

    @AfterAll
    static void closeDatabase() {
        try {
            if (admin != null) new JdbcTemplate(admin).execute("drop schema if exists " + SCHEMA + " cascade");
        } finally {
            if (container != null) container.stop();
        }
    }

    @BeforeEach
    void bindExistingAndroidInstallation() {
        jdbc.update("insert into users(id, pairing_code) values (?, ?)", user, user.toString().substring(0, 16));
        serviceAt(NOW).bindDevice(user, null, new AndroidNotificationDeviceBindRequest(token, "2.0.7", 31, true, true));
    }

    @Test
    void rejectsCompletedSeriesForExistingAndroidRequestAndLeavesQuotaAvailable() throws Exception {
        var series = new TitleEntity(UUID.randomUUID(), TitleType.series, "Finished series");
        when(logs.findByUserId(user)).thenReturn(List.of(
                log(series, Status.IN_PROGRESS, 5, 2),
                log(series, Status.DONE, 1, 3)
        ));

        MockMvcBuilders.standaloneSetup(new AndroidNotificationController(serviceAt(NOW), null)).build()
                .perform(post("/api/android/reminders/next")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"installToken":"%s","timeZone":"Asia/Seoul","locale":"ko",
                                 "notificationPermissionGranted":true,"versionName":"2.0.7","versionCode":31}
                                """.formatted(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminder", nullValue()));
        assertThat(deliveryKeys()).isEmpty();

        var movie = new TitleEntity(UUID.randomUUID(), TitleType.movie, "Old film");
        when(logs.findByUserId(user)).thenReturn(List.of(log(movie, Status.DONE, 8, null)));
        assertThat(serviceAt(NOW).nextReminder(request).reminder().reminderType()).isEqualTo("SEVEN_DAY_GAP");
    }

    @Test
    void suppressesLegacyWeekKeyAcrossWeekChangeAndDeliversAnAdvancedEpisode() {
        var title = new TitleEntity(UUID.randomUUID(), TitleType.series, "In progress series");
        String episodePrefix = "series_continue:" + title.getId() + ":1:";
        jdbc.update("""
                insert into android_notification_deliveries (
                    id, android_device_id, user_id, reminder_type, dedupe_key, title, body, deep_link, created_at
                )
                select ?, id, user_id, 'SERIES_CONTINUE', ?, 'Earlier notice', '', '', ?
                from android_notification_devices where user_id = ?
                """, UUID.randomUUID(), episodePrefix + "2:2026-W49", NOW.minusDays(7), user);
        when(logs.findByUserId(user)).thenReturn(List.of(log(title, Status.IN_PROGRESS, 3, 2)));

        assertThat(serviceAt(NOW).nextReminder(request).reminder()).isNull();
        assertThat(deliveryKeys()).containsExactly(episodePrefix + "2:2026-W49");

        when(logs.findByUserId(user)).thenReturn(List.of(log(title, Status.IN_PROGRESS, 2, 20)));
        assertThat(serviceAt(NOW).nextReminder(request).reminder().reminderType()).isEqualTo("SERIES_CONTINUE");
        assertThat(deliveryKeys()).containsExactlyInAnyOrder(episodePrefix + "2:2026-W49", episodePrefix + "20");
    }

    @Test
    void newDeliveryKeySuppressesRetriesAndDoesNotResetNextWeek() {
        var title = new TitleEntity(UUID.randomUUID(), TitleType.series, "In progress series");
        var progress = log(title, Status.IN_PROGRESS, 3, 2);
        when(logs.findByUserId(user)).thenReturn(List.of(progress));

        var first = serviceAt(NOW).nextReminder(request).reminder();
        assertThat(first.reminderType()).isEqualTo("SERIES_CONTINUE");
        assertThat(first.deliveryId()).isNotNull();
        assertThat(first.deepLink()).contains(title.getId().toString());
        jdbc.update("update android_notification_deliveries set created_at = ? where id = ?", NOW, first.deliveryId());
        assertThat(serviceAt(NOW.plusMinutes(1)).nextReminder(request).reminder()).isNull();

        var movie = new TitleEntity(UUID.randomUUID(), TitleType.movie, "Other record");
        when(logs.findByUserId(user)).thenReturn(List.of(progress, log(movie, Status.DONE, -5, null)));
        assertThat(serviceAt(NOW.plusWeeks(1)).nextReminder(request).reminder()).isNull();
        assertThat(deliveryKeys()).containsExactly("series_continue:" + title.getId() + ":1:2");
    }

    private List<String> deliveryKeys() {
        return jdbc.queryForList(
                "select dedupe_key from android_notification_deliveries where user_id = ?", String.class, user
        );
    }

    private AndroidReminderService serviceAt(OffsetDateTime now) {
        return new AndroidReminderService(jdbc, logs, Clock.fixed(now.toInstant(), ZoneOffset.UTC));
    }

    private static WatchLogEntity log(TitleEntity title, Status status, int daysAgo, Integer episode) {
        var log = new WatchLogEntity(UUID.randomUUID(), title, status);
        log.setWatchedAt(NOW.minusDays(daysAgo));
        if (episode != null) {
            log.setSeasonNumber(1);
            log.setEpisodeNumber(episode);
        }
        return log;
    }
}
