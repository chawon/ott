package com.watchlog.api.service;

import com.watchlog.api.domain.LogOrigin;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.*;
import com.watchlog.api.repo.TitleRepository;
import com.watchlog.api.repo.WatchLogHistoryRepository;
import com.watchlog.api.repo.WatchLogRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.data.jpa.repository.support.JpaRepositoryFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;

/** Actual migrated PostgreSQL, JPA repositories, SyncService and history path. No production data. */
class SyncDeliveryDatabaseTest {
    static PostgreSQLContainer container;
    static DriverManagerDataSource admin;
    static DriverManagerDataSource dataSource;
    static LocalContainerEntityManagerFactoryBean factory;
    static TransactionTemplate tx;
    static JdbcTemplate jdbc;
    static SyncService sync;
    static WatchLogRepository logs;
    static TitleRepository titles;
    static WatchLogHistoryService history;
    static AccountWriteLock writes;
    static final String SCHEMA = "sync_test_" + UUID.randomUUID().toString().replace("-", "");
    static final OffsetDateTime OLD = OffsetDateTime.parse("2020-01-01T12:00:00Z");
    UUID user = UUID.randomUUID();
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();

    @BeforeAll
    static void openDatabase() {
        String url = System.getenv("SYNC_TEST_JDBC_URL");
        if (url == null || url.isBlank()) {
            assumeTrue(DockerClientFactory.instance().isDockerAvailable(), "Requires Docker or disposable SYNC_TEST_JDBC_URL");
            container = new PostgreSQLContainer("postgres:16-alpine");
            container.start();
            admin = new DriverManagerDataSource(container.getJdbcUrl(), container.getUsername(), container.getPassword());
        } else {
            admin = new DriverManagerDataSource(url, System.getenv().getOrDefault("SYNC_TEST_DB_USER", "ergate23"), "");
        }
        new JdbcTemplate(admin).execute("create schema " + SCHEMA);
        dataSource = new DriverManagerDataSource(admin.getUrl(), admin.getUsername(), admin.getPassword());
        var props = new Properties();
        props.setProperty("currentSchema", SCHEMA);
        props.setProperty("ApplicationName", SCHEMA);
        dataSource.setConnectionProperties(props);
        jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject("select current_schema()", String.class)).isEqualTo(SCHEMA);
        Flyway.configure().dataSource(dataSource).schemas(SCHEMA).defaultSchema(SCHEMA).load().migrate();
        factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan("com.watchlog.api.domain");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate",
                "hibernate.physical_naming_strategy", "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        factory.afterPropertiesSet();
        var manager = new JpaTransactionManager(factory.getObject());
        manager.setDataSource(dataSource);
        tx = new TransactionTemplate(manager);
        var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory.getObject());
        var repos = new JpaRepositoryFactory(entityManager);
        titles = repos.getRepository(TitleRepository.class);
        logs = repos.getRepository(WatchLogRepository.class);
        history = new WatchLogHistoryService(repos.getRepository(WatchLogHistoryRepository.class));
        writes = new AccountWriteLock(jdbc);
        sync = new SyncService(titles, logs, history, null, new SyncDeliveryStore(jdbc), writes);
    }

    @AfterAll
    static void closeDatabase() {
        if (factory != null) factory.destroy();
        if (admin != null) new JdbcTemplate(admin).execute("drop schema " + SCHEMA + " cascade");
        if (container != null) container.stop();
    }

    @BeforeEach
    void createPairedDevices() {
        jdbc.update("insert into users(id,pairing_code) values (?,?)", user, UUID.randomUUID().toString().substring(0, 16));
        jdbc.update("insert into user_devices(id,user_id) values (?,?),(?,?)", a, user, b, user);
    }

    @Test
    void deviceWithAnAdvancedLegacyCursorReceivesAnOlderRestoredLogAndTitle() {
        var baseline = tx.execute(status -> sync.pull(null, user, b)).serverTime();
        var cursor = tx.execute(status -> sync.pull(baseline, user, b)).serverTime();
        var title = UUID.randomUUID();
        var log = UUID.randomUUID();
        var titlePayload = new SyncTitlePayload(TitleType.movie, "Isolated restored title", null, null, null, null,
                null, null, null, null, null, null, null, "LOCAL", title.toString());
        var logPayload = new SyncLogPayload(title, Status.DONE, null, "Restored local note", false, null,
                null, null, null, null, null, OLD, null, null, null, null);
        var request = new SyncPushRequest(user, a.toString(), OLD, new SyncChanges(
                List.of(new SyncChange<>(log, "upsert", OLD, logPayload)),
                List.of(new SyncChange<>(title, "upsert", OLD, titlePayload))));
        assertThat(tx.execute(status -> sync.push(request, "en")).accepted()).contains(title, log);
        var checkpoint = cursor;
        var delta = tx.execute(status -> sync.pull(checkpoint, user, b));
        assertThat(delta.changes().logs()).extracting(SyncLogDto::id).contains(log);
        assertThat(delta.changes().titles()).extracting(SyncTitleDto::id).contains(title);
        assertThat(delta.changes().logs().stream().filter(row -> row.id().equals(log)).findFirst().orElseThrow().updatedAt())
                .isEqualTo(OLD);
    }

    @Test
    void oldUpdatesAndBothDeletionSignalsTravelWithoutChangingTheirLogicalVersions() {
        var row = restore(OLD, "first");
        var cursor = readyCursor();
        assertThat(pushLog(row, OLD.plusDays(1), "edited").accepted()).contains(row.log());
        var edited = pull(cursor);
        assertThat(edited.changes().logs()).filteredOn(r -> r.id().equals(row.log()))
                .singleElement().satisfies(r -> {
                    assertThat(r.note()).isEqualTo("edited");
                    assertThat(r.updatedAt()).isEqualTo(OLD.plusDays(1));
                });
        var deletion = OLD.plusDays(2);
        var request = new SyncPushRequest(user, a.toString(), deletion, new SyncChanges(
                List.of(new SyncChange<>(row.log(), "delete", deletion, null)),
                List.of(new SyncChange<>(row.title(), "delete", deletion, null))));
        assertThat(tx.execute(status -> sync.push(request, "ko")).accepted()).contains(row.log(), row.title());
        var deleted = pull(edited.serverTime());
        assertThat(deleted.changes().logs()).filteredOn(r -> r.id().equals(row.log())).singleElement()
                .satisfies(r -> assertThat(r.deletedAt()).isEqualTo(deletion));
        assertThat(deleted.changes().titles()).filteredOn(r -> r.id().equals(row.title())).singleElement()
                .satisfies(r -> assertThat(r.deletedAt()).isEqualTo(deletion));
        assertThat(tx.execute(status -> sync.push(request, "ko")).accepted()).contains(row.log(), row.title());
        assertThat(pull(deleted.serverTime()).changes().logs()).isEmpty();
    }

    @Test
    void unchangedTitleIsIncludedWithAnOldLogAndNonSyncMetadataWritesAreCaptured() {
        var row = restore(OLD, "first");
        var cursor = readyCursor();
        pushLog(row, OLD.plusDays(1), "changed log only");
        var changed = pull(cursor);
        assertThat(changed.changes().titles()).extracting(SyncTitleDto::id).contains(row.title());
        jdbc.update("update titles set name = 'Metadata updated without logical clock rewrite' where id = ?", row.title());
        var metadata = pull(changed.serverTime());
        assertThat(metadata.changes().titles()).filteredOn(r -> r.id().equals(row.title())).singleElement()
                .satisfies(r -> assertThat(r.name()).isEqualTo("Metadata updated without logical clock rewrite"));
        assertThat(jdbc.queryForObject("select updated_at from titles where id = ?", OffsetDateTime.class, row.title())).isEqualTo(OLD);
    }

    @Test
    void lostResponseRetryReplaysTheChangeAndTheAcknowledgedCursorThenReturnsEmpty() {
        var row = restore(OLD, "first");
        var cursor = readyCursor();
        pushLog(row, OLD.plusDays(1), "must replay");
        var first = pull(cursor);
        long histories = jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log());
        var retry = pull(cursor); // Its response was not applied, so the old cursor must not acknowledge it.
        assertThat(first.changes().logs()).extracting(SyncLogDto::id).contains(row.log());
        assertThat(retry.changes().logs()).extracting(SyncLogDto::id).contains(row.log());
        assertThat(jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log())).isEqualTo(histories);
        var next = pull(retry.serverTime());
        assertThat(next.changes().logs()).isEmpty();
        assertThat(next.changes().titles()).isEmpty();
    }

    @Test
    void futureClientVersionsDoNotRepeatForeverAndNewerRemoteEditStillWins() {
        var row = restore(OLD, "first");
        var cursor = readyCursor();
        var future = OffsetDateTime.parse("2040-01-01T00:00:00Z");
        pushLog(row, future, "future remote edit");
        jdbc.update("update titles set updated_at = ? where id = ?",future,row.title());
        var changed = pull(cursor);
        assertThat(changed.changes().logs()).filteredOn(r -> r.id().equals(row.log())).singleElement()
                .satisfies(r -> assertThat(r.updatedAt()).isEqualTo(future));
        assertThat(pushLog(row, OLD.plusDays(1), "older recovery").rejected()).extracting(SyncReject::reason).contains("stale");
        var next = pull(changed.serverTime());
        assertThat(next.changes().logs()).isEmpty();
        assertThat(next.changes().titles()).isEmpty();
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, row.log())).isEqualTo("future remote edit");
    }

    @Test
    void exactPushReplayDoesNotDuplicateHistoryOrReceiptsAndAnEqualConflictKeepsRemote() {
        var at = OLD.withNano(123456789);
        var row = restore(at, "committed version");
        var cursor = readyCursor();
        long histories = jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log());
        assertThat(pushLog(row, at, "committed version").accepted()).contains(row.log());
        assertThat(pushLog(row, at, "different equal-time version").rejected()).extracting(SyncReject::reason).contains("stale");
        assertThat(jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log())).isEqualTo(histories);
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, row.log())).isEqualTo("committed version");
        assertThat(pull(cursor).changes().logs()).isEmpty();
    }

    @Test
    void canonicalDuplicateReplayKeepsOneRowAndDoesNotAppendHistory() {
        var row = restore(OLD, "same record");
        long histories = jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log());
        var alias = UUID.randomUUID();
        var request = new SyncPushRequest(user, a.toString(), OLD, new SyncChanges(
                List.of(new SyncChange<>(alias, "upsert", OLD, payload(row.title(), "same record"))), List.of()));
        assertThat(tx.execute(status -> sync.push(request, "ko")).accepted()).contains(alias);
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where user_id = ? and title_id = ?", Integer.class, user, row.title())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Long.class, row.log())).isEqualTo(histories);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void explicitSeasonSwitchAndClearAreDeliveredOnceWithOriginalHistory(boolean mergeByTitle) {
        var row = new Row(UUID.randomUUID(), UUID.randomUUID());
        jdbc.update("""
                insert into titles(id, type, name, year, poster_url, updated_at)
                values (?, 'series', 'Original title', 2016, '/original.jpg', ?)
                """, row.title(), OLD);
        var id = mergeByTitle ? UUID.randomUUID() : row.log();
        var original = """
                {"seasonNumber":1,"episodeNumber":7,"seasonYear":2016,"seasonPosterUrl":"/first.jpg","note":"original"}
                """;
        assertThat(pushLogFields(row, row.log(), OLD, original).accepted()).containsExactly(row.log());
        var legacyAt = OLD.plusHours(1);
        assertThat(pushLogFields(row, id, legacyAt, """
                {"seasonNumber":null,"episodeNumber":null,"seasonPosterUrl":null,"seasonYear":null,"note":"legacy"}
                """).accepted()).containsExactly(id);
        var cursor = readyCursor();
        var switchAt = legacyAt.plusHours(1);
        var second = """
                {"replaceSeason":true,"seasonNumber":2,"episodeNumber":null,"seasonYear":2026,"seasonPosterUrl":null}
                """;
        for (int i = 0; i < 2; i++) assertThat(pushLogFields(row, id, switchAt, second).accepted()).containsExactly(id);
        var switched = pull(cursor);
        assertThat(switched.changes().logs()).singleElement().satisfies(log -> {
            assertThat(log.id()).isEqualTo(row.log());
            assertThat(log.titleId()).isEqualTo(row.title());
            assertThat(log.seasonNumber()).isEqualTo(2);
            assertThat(log.episodeNumber()).isNull();
            assertThat(log.seasonPosterUrl()).isNull();
            assertThat(log.seasonYear()).isEqualTo(2026);
            assertThat(log.note()).isEqualTo("legacy");
        });
        assertThat(switched.changes().titles()).filteredOn(t -> t.id().equals(row.title())).singleElement()
                .satisfies(title -> {
                    assertThat(title.year()).isEqualTo(2016);
                    assertThat(title.posterUrl()).isEqualTo("/original.jpg");
                });
        var clear = """
                {"replaceSeason":true,"seasonNumber":null,"episodeNumber":null,"seasonPosterUrl":null,"seasonYear":null}
                """;
        assertThat(pushLogFields(row, id, switchAt, clear).rejected()).containsExactly(new SyncReject(id, "stale"));
        assertThat(pushLogFields(row, id, switchAt, """
                {"replaceSeason":false,"seasonNumber":null}
                """).accepted()).containsExactly(id);
        assertThat(pull(switched.serverTime()).changes().logs()).isEmpty();
        var beforeClear = readyCursor();
        var clearAt = switchAt.plusHours(1);
        for (int i = 0; i < 2; i++) assertThat(pushLogFields(row, id, clearAt, clear).accepted()).containsExactly(id);
        var cleared = pull(beforeClear);
        assertThat(cleared.changes().logs()).singleElement().satisfies(log -> {
            assertThat(log.id()).isEqualTo(row.log());
            assertThat(log.seasonNumber()).isNull();
            assertThat(log.episodeNumber()).isNull();
            assertThat(log.seasonPosterUrl()).isNull();
            assertThat(log.seasonYear()).isNull();
        });
        assertThat(pull(cleared.serverTime()).changes().logs()).isEmpty();
        var snapshots = history.list(row.log(), user, 20);
        assertThat(snapshots).hasSize(4);
        assertThat(snapshots.getFirst().getSeasonNumber()).isNull();
        assertThat(snapshots.get(1).getSeasonNumber()).isEqualTo(2);
        assertThat(snapshots.get(1).getEpisodeNumber()).isNull();
        assertThat(snapshots.subList(2, 4)).allSatisfy(snapshot -> {
            assertThat(snapshot.getSeasonNumber()).isEqualTo(1);
            assertThat(snapshot.getEpisodeNumber()).isEqualTo(7);
            assertThat(snapshot.getSeasonYear()).isEqualTo(2016);
            assertThat(snapshot.getSeasonPosterUrl()).isEqualTo("/first.jpg");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void ratingClearIsDeliveredOnceAndKeepsTheCanonicalId(boolean mergeByTitle) {
        var row = restore(OLD, "original note");
        var id = mergeByTitle ? UUID.randomUUID() : row.log();
        var selectedAt = OLD.plusHours(1);
        assertThat(pushLogFields(row, id, selectedAt, """
                {"rating":4.5,"clearRating":false}
                """).accepted()).containsExactly(id);
        assertThat(pushLogFields(row, id, selectedAt, """
                {"rating":4.49}
                """).accepted()).containsExactly(id);

        var legacyAt = selectedAt.plusHours(1);
        assertThat(pushLogFields(row, id, legacyAt, """
                {"rating":null,"note":"Old client edit"}
                """).accepted()).containsExactly(id);
        assertThat(history.list(row.log(), user, 50).getFirst().getRating()).isEqualByComparingTo("4.5");
        var cursor = readyCursor();
        var historyBeforeClear = history.list(row.log(), user, 50).size();

        String clear = """
                {"rating":null,"clearRating":true}
                """;
        assertThat(pushLogFields(row, id, legacyAt, clear).rejected())
                .containsExactly(new SyncReject(id, "stale"));
        assertThat(pushLogFields(row, id, legacyAt, """
                {"rating":3.0,"clearRating":true}
                """).rejected()).containsExactly(new SyncReject(id, "invalid_log_payload"));

        var clearAt = legacyAt.plusHours(1);
        assertThat(pushLogFields(row, id, clearAt, clear).accepted()).containsExactly(id);
        var delivered = pull(cursor);
        assertThat(delivered.changes().logs()).singleElement().satisfies(log -> {
            assertThat(log.id()).isEqualTo(row.log());
            assertThat(log.rating()).isNull();
        });
        assertThat(history.list(row.log(), user, 50)).hasSize(historyBeforeClear + 1);
        assertThat(history.list(row.log(), user, 50).getFirst().getRating()).isNull();

        assertThat(pushLogFields(row, id, clearAt, clear).accepted()).containsExactly(id);
        assertThat(pushLogFields(row, id, clearAt, """
                {"rating":3.0}
                """).rejected()).containsExactly(new SyncReject(id, "stale"));
        assertThat(history.list(row.log(), user, 50)).hasSize(historyBeforeClear + 1);
        assertThat(pull(delivered.serverTime()).changes().logs()).isEmpty();

        assertThat(pushLogFields(row, id, clearAt.plusHours(1), """
                {"note":"Old client edited again"}
                """).accepted()).containsExactly(id);
        assertThat(history.list(row.log(), user, 50).getFirst().getRating()).isNull();
        assertThat(jdbc.queryForList("select id from watch_logs where user_id = ? and title_id = ?",
                UUID.class, user, row.title())).containsExactly(row.log());
    }

    @Test
    void aCommitAfterTheReadersCheckpointIsPublishedLaterEvenIfItsSequenceWasAllocatedFirst() throws Exception {
        var cursor = readyCursor();
        var slowTitle = UUID.randomUUID();
        var slowLog = UUID.randomUUID();
        try (var slow = dataSource.getConnection()) {
            slow.setAutoCommit(false);
            try (var statement = slow.createStatement()) {
                statement.execute("insert into titles(id,type,name,updated_at) values ('"+slowTitle+"','movie','Slow isolated title','2020-01-01Z')");
                statement.execute("insert into watch_logs(id,title_id,user_id,status,watched_at,updated_at) values ('"+slowLog+"','"+slowTitle+"','"+user+"','DONE','2020-01-01Z','2020-01-01Z')");
            }
            var later = restore(OLD, "commits first");
            var observed = pull(cursor);
            assertThat(observed.changes().logs()).extracting(SyncLogDto::id).contains(later.log()).doesNotContain(slowLog);
            slow.commit();
            var delivered = pull(observed.serverTime());
            assertThat(delivered.changes().logs()).extracting(SyncLogDto::id).contains(slowLog);
            assertThat(delivered.changes().titles()).extracting(SyncTitleDto::id).contains(slowTitle);
            assertThat(pull(delivered.serverTime()).changes().logs()).isEmpty();
        }
    }

    @Test
    void aCalendarCursorExpiresWhenAnEarlierTransactionCommitsAfterTheFirstPage() throws Exception {
        var older = restore(OLD, "earlier record");
        var newer = restore(OLD.plusDays(1), "later record");
        var calendar = new MonthlyCalendarService(mock(AuthService.class), logs, JdbcClient.create(jdbc));
        var reads = new TransactionTemplate(tx.getTransactionManager());
        reads.setReadOnly(true);
        reads.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        Function<String, MonthlyCalendarService.MonthPage> read = cursor -> reads.execute(
                status -> calendar.month(user, a, "2020-01", "UTC", "all", "false", "1", cursor));

        try (var slow = dataSource.getConnection()) {
            slow.setAutoCommit(false);
            try (var statement = slow.prepareStatement("update watch_logs set note = ? where id = ?")) {
                statement.setString(1, "slow edit");
                statement.setObject(2, older.log());
                assertThat(statement.executeUpdate()).isOne();
            }
            assertThat(jdbc.update("update watch_logs set note = ?, watched_at = ? where id = ?",
                    "fast edit", OLD.plusDays(1), newer.log())).isOne();

            var page = read.apply(null);
            assertThat(page.complete()).isFalse();
            assertThat(page.items()).extracting(WatchLogDto::note).containsExactly("fast edit");
            assertThat(read.apply(page.nextCursor()).items()).extracting(WatchLogDto::note).containsExactly("earlier record");

            slow.commit();
            assertThatThrownBy(() -> read.apply(page.nextCursor()))
                    .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                        assertThat(error.getReason()).isEqualTo("cursor_stale");
                    });
            assertThat(read.apply(read.apply(null).nextCursor()).items()).extracting(WatchLogDto::note).containsExactly("slow edit");
        }
    }

    @Test
    void aRolledBackWriteLeavesNeitherPayloadNorPendingReceipt() throws Exception {
        var cursor = readyCursor();
        var title = UUID.randomUUID();
        try (var connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("insert into titles(id,type,name,updated_at) values ('"+title+"','movie','Must roll back','2020-01-01Z')");
            }
            connection.rollback();
        }
        var next = pull(cursor);
        assertThat(next.changes().titles()).extracting(SyncTitleDto::id).doesNotContain(title);
        assertThat(jdbc.queryForObject("select count(*) from sync_pending_changes where entity_id = ?", Integer.class, title)).isZero();
    }

    @Test
    void rolledBackPublicationCannotAcknowledgeOrLoseThePendingChange() {
        var row = restore(OLD,"first");
        var cursor = readyCursor();
        pushLog(row,OLD.plusDays(1),"must survive reader rollback");
        tx.execute(status -> {
            var response = sync.pull(cursor,user,b);
            assertThat(response.changes().logs()).extracting(SyncLogDto::id).contains(row.log());
            status.setRollbackOnly();
            return response;
        });
        assertThat(jdbc.queryForObject("select count(*) from sync_pending_changes where entity_id = ?",Integer.class,row.log())).isPositive();
        var retried = pull(cursor);
        assertThat(retried.changes().logs()).extracting(SyncLogDto::id).contains(row.log());
        assertThat(pull(retried.serverTime()).changes().logs()).isEmpty();
    }

    @Test
    void physicalAccountCleanupAlsoRemovesCursorAndLogDeliveryMetadata() {
        var row = restore(OLD,"private fixture");
        readyCursor();
        jdbc.update("delete from watch_logs where user_id = ?",user);
        jdbc.update("delete from user_devices where user_id = ?",user);
        jdbc.update("delete from users where id = ?",user);
        assertThat(jdbc.queryForObject("select count(*) from sync_device_cursors where user_id = ?",Integer.class,user)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from sync_deliveries where entity_type = 'log' and entity_id = ?",Integer.class,row.log())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from sync_pending_changes where entity_id = ?",Integer.class,row.log())).isZero();
    }

    @Test
    void upgradingV32RepairsAPreviouslyMissedLegacyCursorWithoutRewritingUserTimestamps() {
        String upgradeSchema = "sync_upgrade_"+UUID.randomUUID().toString().replace("-","");
        new JdbcTemplate(admin).execute("create schema "+upgradeSchema);
        var upgrade = new DriverManagerDataSource(admin.getUrl(),admin.getUsername(),admin.getPassword());
        var properties = new Properties();
        properties.setProperty("currentSchema",upgradeSchema);
        upgrade.setConnectionProperties(properties);
        var sql = new JdbcTemplate(upgrade);
        LocalContainerEntityManagerFactoryBean upgradeFactory = null;
        try {
            Flyway.configure().dataSource(upgrade).schemas(upgradeSchema).defaultSchema(upgradeSchema).target("32").load().migrate();
            var owner = UUID.randomUUID();var device = UUID.randomUUID();var title = UUID.randomUUID();var log = UUID.randomUUID();
            sql.update("insert into users(id,pairing_code) values (?,?)",owner,owner.toString().substring(0,16));
            sql.update("insert into user_devices(id,user_id) values (?,?)",device,owner);
            sql.update("insert into titles(id,type,name,updated_at) values (?,'movie','Missed before V33',?)",title,OLD);
            sql.update("insert into watch_logs(id,title_id,user_id,status,watched_at,updated_at) values (?,?,?,'DONE',?,?)",log,title,owner,OLD,OLD);
            var legacyCursor = OffsetDateTime.now();
            assertThat(sql.queryForObject("select count(*) from watch_logs where updated_at > ?",Integer.class,legacyCursor)).isZero();
            Flyway.configure().dataSource(upgrade).schemas(upgradeSchema).defaultSchema(upgradeSchema).load().migrate();
            assertThat(sql.queryForObject("select updated_at from watch_logs where id = ?",OffsetDateTime.class,log)).isEqualTo(OLD);
            assertThat(sql.queryForObject("select count(*) from sync_pending_changes",Integer.class)).isZero();
            upgradeFactory = new LocalContainerEntityManagerFactoryBean();
            upgradeFactory.setDataSource(upgrade);
            upgradeFactory.setPackagesToScan("com.watchlog.api.domain");
            upgradeFactory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            upgradeFactory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto","validate",
                    "hibernate.physical_naming_strategy","org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            upgradeFactory.afterPropertiesSet();
            var manager = new JpaTransactionManager(upgradeFactory.getObject());manager.setDataSource(upgrade);
            var transaction = new TransactionTemplate(manager);
            var repositoryFactory = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(upgradeFactory.getObject()));
            var service = new SyncService(repositoryFactory.getRepository(TitleRepository.class),repositoryFactory.getRepository(WatchLogRepository.class),
                    new WatchLogHistoryService(repositoryFactory.getRepository(WatchLogHistoryRepository.class)),null,new SyncDeliveryStore(sql),new AccountWriteLock(sql));
            var repaired = transaction.execute(status -> service.pull(legacyCursor,owner,device));
            assertThat(repaired.changes().logs()).extracting(SyncLogDto::id).containsExactly(log);
            assertThat(repaired.changes().titles()).extracting(SyncTitleDto::id).contains(title);
            assertThat(transaction.execute(status -> service.pull(repaired.serverTime(),owner,device)).changes().logs()).isEmpty();
            assertThat(sql.queryForObject("select count(*) from watch_log_history",Integer.class)).isZero();
        } finally {
            if (upgradeFactory != null) upgradeFactory.destroy();
            new JdbcTemplate(admin).execute("drop schema "+upgradeSchema+" cascade");
        }
    }

    @Test
    void cursorIssuedByTheOldImageAfterBootstrapForcesRepairInsteadOfSkippingPublishedChanges() {
        var row = restore(OLD, "first");
        readyCursor();
        pushLog(row, OLD.plusDays(1), "changed while old image exists");
        tx.execute(status -> sync.pull(null, user, a)); // Another new-image client publishes first.
        var oldImageCursor = jdbc.queryForObject("select clock_timestamp() + interval '1 minute'", OffsetDateTime.class);
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where id = ? and updated_at > ?", Integer.class, row.log(), oldImageCursor)).isZero();
        var repaired = pull(oldImageCursor);
        assertThat(repaired.changes().logs()).filteredOn(r -> r.id().equals(row.log())).singleElement()
                .satisfies(r -> assertThat(r.note()).isEqualTo("changed while old image exists"));
        assertThat(pull(repaired.serverTime()).changes().logs()).isEmpty();
    }

    @Test
    void moreThan250ChangesAtOnePublicationBoundaryAreCompleteThenEmpty() {
        var cursor = readyCursor();
        jdbc.update("""
                insert into titles(id,type,name,updated_at)
                select md5(cast(? as text)||'.title.'||i)::uuid,'movie','Boundary '||i,'2020-01-01Z'::timestamptz
                from generate_series(1,251) i
                """, user);
        jdbc.update("""
                insert into watch_logs(id,title_id,user_id,status,watched_at,updated_at)
                select md5(cast(? as text)||'.log.'||i)::uuid,md5(cast(? as text)||'.title.'||i)::uuid,
                       cast(? as uuid),'DONE','2020-01-01Z'::timestamptz,'2020-01-01Z'::timestamptz
                from generate_series(1,251) i
                """, user,user,user);
        var all = pull(cursor);
        assertThat(all.changes().logs()).hasSize(251);
        assertThat(all.changes().logs()).extracting(SyncLogDto::id).doesNotHaveDuplicates();
        var next = pull(all.serverTime());
        assertThat(next.changes().logs()).isEmpty();
        assertThat(next.changes().titles()).isEmpty();
    }

    @Test
    void restClearWritesANullSnapshotAndOlderPartialEditsPreserveTheCurrentRating() {
        var service = new LogService(logs, new TitleService(titles, null), history, writes);
        var mapper = new ObjectMapper();
        var create = mapper.readValue("""
                {"titleType":"movie","titleName":"REST rating","status":"DONE","rating":4.5}
                """, CreateWatchLogRequest.class);
        UUID id = tx.execute(status -> service.create(create, user, "ko")).getId();

        var legacy = mapper.readValue("""
                {"rating":null,"note":"Legacy note"}
                """, UpdateWatchLogRequest.class);
        var beforeClear = tx.execute(status -> service.update(id, legacy, user));
        assertThat(beforeClear.getRating()).isEqualByComparingTo("4.5");
        int historyBeforeClear = history.list(id, user, 50).size();
        var cursor = readyCursor();

        var invalid = mapper.readValue("""
                {"rating":3.0,"clearRating":true,"note":"Must not change"}
                """, UpdateWatchLogRequest.class);
        assertThatThrownBy(() -> tx.execute(status -> service.update(id, invalid, user)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(history.list(id, user, 50)).hasSize(historyBeforeClear);

        var clear = mapper.readValue("""
                {"rating":null,"clearRating":true}
                """, UpdateWatchLogRequest.class);
        var cleared = tx.execute(status -> service.update(id, clear, user));
        assertThat(cleared.getRating()).isNull();
        assertThat(cleared.getNote()).isEqualTo("Legacy note");
        assertThat(history.list(id, user, 50).getFirst().getRating()).isNull();
        assertThat(pull(cursor).changes().logs()).singleElement()
                .satisfies(log -> {
                    assertThat(log.id()).isEqualTo(id);
                    assertThat(log.rating()).isNull();
                });

        var afterClear = tx.execute(status -> service.update(id, legacy, user));
        assertThat(afterClear.getRating()).isNull();
    }

    @Test
    void restLogServiceAndBulkOwnershipChangesUseTheSameJournalWithoutRewritingLogicalTime() throws Exception {
        var title = tx.execute(status -> new TitleService(titles, null).createIfNeeded(TitleType.movie,"REST isolated",null,null));
        var cursor = readyCursor();
        var request = new tools.jackson.databind.ObjectMapper().readValue(
                "{\"titleId\":\""+title.getId()+"\",\"status\":\"DONE\",\"note\":\"REST service\"}", CreateWatchLogRequest.class);
        var logService = new LogService(logs,new TitleService(titles,null),history,writes);
        var log = tx.execute(status -> logService.create(request,user,"ko"));
        var next = pull(cursor);
        assertThat(next.changes().logs()).extracting(SyncLogDto::id).contains(log.getId());
        var previousLogical = log.getUpdatedAt();
        // This is the same SQL-only ownership change used by the existing merge/orphan paths.
        jdbc.update("update watch_logs set user_id = null where id = ?",log.getId());
        jdbc.update("update watch_logs set user_id = ? where id = ?",user,log.getId());
        var moved = pull(next.serverTime());
        assertThat(moved.changes().logs()).extracting(SyncLogDto::id).contains(log.getId());
        assertThat(jdbc.queryForObject("select updated_at from watch_logs where id = ?",OffsetDateTime.class,log.getId()).toInstant())
                .isEqualTo(previousLogical.toInstant().truncatedTo(java.time.temporal.ChronoUnit.MICROS).plusNanos(
                        previousLogical.getNano()%1000>=500 ? 1000 : 0));
    }

    @Test
    void simultaneousSyncPushesCompareAgainstTheCommittedNewerVersion() throws Exception {
        var row = restore(OLD,"first");
        var written = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var newer = pool.submit(() -> tx.execute(status -> {
                var result = sync.push(logRequest(row,OLD.plusDays(3),"newer committed edit"),"ko");
                logs.flush();
                written.countDown();
                try { assertThat(release.await(10,TimeUnit.SECONDS)).isTrue(); }
                catch (InterruptedException error) { throw new RuntimeException(error); }
                return result;
            }));
            assertThat(written.await(10,TimeUnit.SECONDS)).isTrue();
            var older = pool.submit(() -> tx.execute(status -> sync.push(logRequest(row,OLD.plusDays(1),"older racing edit"),"ko")));
            try {
                boolean blocked = false;
                for (int i=0;i<100;i++) {
                    blocked = jdbc.queryForObject("select count(*) from pg_stat_activity where application_name = ? and wait_event_type = 'Lock'",Integer.class,SCHEMA)>0;
                    if (blocked) break;
                    Thread.sleep(20);
                }
                assertThat(blocked).isTrue();
            } finally { release.countDown(); }
            assertThat(newer.get(10,TimeUnit.SECONDS).accepted()).contains(row.log());
            assertThat(older.get(10,TimeUnit.SECONDS).rejected()).extracting(SyncReject::reason).contains("stale");
        } finally { release.countDown(); }
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?",String.class,row.log())).isEqualTo("newer committed edit");
    }

    @Test
    void successfulRestEditCannotBeOverwrittenByAnOlderSyncThatReadBeforeItsCommit() throws Exception {
        var row = restore(OLD,"before REST");
        var request = new tools.jackson.databind.ObjectMapper().readValue(
                "{\"status\":\"DONE\",\"note\":\"newer REST edit\"}",UpdateWatchLogRequest.class);
        var service = new LogService(logs,new TitleService(titles,null),history,writes);
        var result = mixedWriteRace(row,() -> service.update(row.log(),request,user));
        assertThat(result.rejected()).extracting(SyncReject::reason).contains("stale");
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?",String.class,row.log())).isEqualTo("newer REST edit");
    }

    @Test
    void commentBackedRecordEditCannotBeOverwrittenByAnOlderSync() throws Exception {
        var row = restore(OLD,"before comment");
        var repositories = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()));
        var discussions = new DiscussionService(repositories.getRepository(com.watchlog.api.repo.DiscussionRepository.class),logs);
        var discussion = tx.execute(status -> discussions.ensureForTitle(titles.findById(row.title()).orElseThrow(),"ko"));
        var service = new CommentService(repositories.getRepository(com.watchlog.api.repo.CommentRepository.class),discussions,
                new TitleService(titles,null),logs,history,writes);
        var result = mixedWriteRace(row,() -> service.create(discussion.getId(),"newer comment record",user,List.of(),true,"ko"));
        assertThat(result.rejected()).extracting(SyncReject::reason).contains("stale");
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?",String.class,row.log())).isEqualTo("newer comment record");
    }

    @Test
    void canonicalAccountMergeCannotBeOverwrittenByAnOlderTargetAccountSync() throws Exception {
        var row = restore(OLD,"before account merge");
        var fromUser = mergeSourceUser();
        var fromLog = UUID.randomUUID();
        jdbc.update("insert into watch_logs(id,title_id,user_id,status,note,watched_at,updated_at) values (?,?,?,'DONE','merge winner',?,?)",
                fromLog,row.title(),fromUser,OLD,OLD.plusYears(2));
        var service = pairingService();
        String code = pairingCode();
        var result = mixedWriteRace(row,() -> service.pair(code,fromUser,"isolated merge","windows_native"));
        assertThat(result.rejected()).extracting(SyncReject::reason).contains("stale");
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?",String.class,row.log())).isEqualTo("merge winner");
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where id = ?",Integer.class,fromLog)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where user_id = ? and title_id = ?",Integer.class,user,row.title())).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"source", "target", "both"})
    void codePairPreservesMissingCurrentVersionsAndRollsBackBeforeSourceAccountDeletion(String missing) {
        boolean sourceMissing = !missing.equals("target");
        boolean targetMissing = !missing.equals("source");
        OffsetDateTime targetVersion = OLD.plusDays(2);
        OffsetDateTime sourceVersion = OLD.plusDays(missing.equals("source") ? 1 : 3);
        var target = restore(targetVersion, "target tracked history");
        var sourceUser = mergeSourceUser();
        var sourceLog = UUID.randomUUID();
        var sourceDevice = UUID.randomUUID();
        jdbc.update("insert into user_devices(id, user_id) values (?, ?)", sourceDevice, sourceUser);
        jdbc.update("""
                insert into watch_logs(id, title_id, user_id, status, note, watched_at, updated_at)
                values (?, ?, ?, 'DONE', 'source tracked history', ?, ?)
                """, sourceLog, target.title(), sourceUser, OLD, sourceVersion);
        tx.executeWithoutResult(status -> history.recordSnapshot(logs.findById(sourceLog).orElseThrow()));
        var originalTarget = snapshots(user, target.log());
        var originalSource = snapshots(sourceUser, sourceLog);
        assertThat(originalTarget).hasSize(1);
        assertThat(originalSource).hasSize(1);

        String targetNote = targetMissing ? "target version without history" : "target tracked history";
        String sourceNote = sourceMissing ? "source version without history" : "source tracked history";
        if (targetMissing) {
            jdbc.update("update watch_logs set note = ?, season_number = 1 where id = ?", targetNote, target.log());
        }
        if (sourceMissing) {
            jdbc.update("""
                    update watch_logs set note = ?, season_number = 2, episode_number = 7,
                        season_year = 2024, origin = 'COMMENT' where id = ?
                    """, sourceNote, sourceLog);
        }
        int pendingBefore = pendingForPair(target.log(), sourceLog);

        jdbc.execute("""
                create function fail_pair_before_account_delete() returns trigger language plpgsql as $$
                begin
                    if not exists (select 1 from watch_log_history where id = '%s' and log_id = '%s') then
                        raise exception 'pair did not move the existing snapshot';
                    end if;
                    raise exception 'forced failure before deleting the source account';
                end;
                $$
                """.formatted(originalSource.getFirst().id(), target.log()));
        jdbc.execute("""
                create trigger fail_pair_before_account_delete before delete on users for each row
                when (old.id = '%s') execute function fail_pair_before_account_delete()
                """.formatted(sourceUser));
        var service = pairingService();
        String code = pairingCode();
        try {
            assertThatThrownBy(() -> tx.execute(status -> service.pair(code, sourceUser, "isolated merge")))
                    .hasStackTraceContaining("forced failure before deleting the source account");
            assertThat(snapshots(user, target.log())).isEqualTo(originalTarget);
            assertThat(snapshots(sourceUser, sourceLog)).isEqualTo(originalSource);
            assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, target.log()))
                    .isEqualTo(targetNote);
            assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, sourceLog))
                    .isEqualTo(sourceNote);
            assertThat(jdbc.queryForObject("select count(*) from user_devices where user_id = ?", Integer.class, user))
                    .isEqualTo(2);
            assertThat(jdbc.queryForObject("select count(*) from user_devices where id = ?", Integer.class, sourceDevice))
                    .isOne();
            assertThat(pendingForPair(target.log(), sourceLog)).isEqualTo(pendingBefore);
        } finally {
            jdbc.execute("drop trigger fail_pair_before_account_delete on users");
            jdbc.execute("drop function fail_pair_before_account_delete()");
        }

        tx.execute(status -> service.pair(code, sourceUser, "isolated merge"));
        var merged = snapshots(user, target.log());
        assertThat(merged).hasSize(2 + (sourceMissing ? 1 : 0) + (targetMissing ? 1 : 0))
                .extracting(WatchLogHistoryDto::id)
                .contains(originalTarget.getFirst().id(), originalSource.getFirst().id());
        if (targetMissing) {
            assertThat(merged).filteredOn(row -> targetNote.equals(row.note())).singleElement().satisfies(row -> {
                assertThat(row.recordedAt().toInstant()).isEqualTo(targetVersion.toInstant());
                assertThat(row.seasonNumber()).isEqualTo(1);
            });
        }
        if (sourceMissing) {
            assertThat(merged).filteredOn(row -> sourceNote.equals(row.note())).singleElement().satisfies(row -> {
                assertThat(row.recordedAt().toInstant()).isEqualTo(sourceVersion.toInstant());
                assertThat(row.seasonNumber()).isEqualTo(2);
                assertThat(row.episodeNumber()).isEqualTo(7);
                assertThat(row.seasonYear()).isEqualTo(2024);
                assertThat(row.origin()).isEqualTo(LogOrigin.COMMENT);
            });
        }
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, target.log()))
                .isEqualTo(sourceVersion.isAfter(targetVersion) ? sourceNote : targetNote);
        tx.execute(status -> service.pair(code, sourceUser, "isolated replay"));
        assertThat(snapshots(user, target.log())).isEqualTo(merged);
    }

    @Test
    void aSourceTombstoneAndItsHistoryTransferSeparatelyFromTheActiveRecord() {
        var target = restore(OLD, "target survives");
        var sourceUser = mergeSourceUser();
        var tombstone = UUID.randomUUID();
        jdbc.update("""
                insert into watch_logs(id, title_id, user_id, status, note, watched_at, updated_at)
                values (?, ?, ?, 'DONE', 'deleted source', ?, ?)
                """, tombstone, target.title(), sourceUser, OLD, OLD);
        tx.executeWithoutResult(status -> history.recordSnapshot(logs.findById(tombstone).orElseThrow()));
        String savedHistory = jdbc.queryForObject("select to_jsonb(h)::text from watch_log_history h where log_id = ?",
                String.class, tombstone);
        var deletedAt = OLD.plusDays(1);
        jdbc.update("update watch_logs set deleted_at = ?, updated_at = ? where id = ?", deletedAt, deletedAt, tombstone);
        var before = snapshots(user, target.log());
        var service = pairingService();
        String code = pairingCode();
        tx.execute(status -> service.pair(code, sourceUser, "isolated merge"));
        assertThat(jdbc.queryForObject("select note from watch_logs where id = ?", String.class, target.log()))
                .isEqualTo("target survives");
        assertThat(snapshots(user, target.log())).isEqualTo(before);
        assertThat(jdbc.queryForObject("select user_id from watch_logs where id = ?", UUID.class, tombstone))
                .isEqualTo(user);
        assertThat(jdbc.queryForObject("select deleted_at from watch_logs where id = ?", OffsetDateTime.class, tombstone)
                .toInstant()).isEqualTo(deletedAt.toInstant());
        assertThat(jdbc.queryForObject("select to_jsonb(h)::text from watch_log_history h where log_id = ?",
                String.class, tombstone)).isEqualTo(savedHistory);
        assertThat(snapshots(user, tombstone)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void analyticsOriginFollowsPairingDirectionWithoutChangingTheRepresentativeOrHistory(
            boolean sourceExcluded, boolean targetExcluded) {
        var target = restore(OLD, "original target");
        var separate = restore(OLD, "different source work");
        var source = mergeSourceUser();
        jdbc.update("update watch_logs set user_id = ? where id = ?", source, separate.log());
        var collision = UUID.randomUUID();
        var tombstone = UUID.randomUUID();
        jdbc.update("""
                insert into watch_logs (id, title_id, user_id, status, watched_at, updated_at, deleted_at)
                values (?, ?, ?, 'DONE', ?, ?, null), (?, ?, ?, 'DONE', ?, ?, ?)
                """, collision, target.title(), source, OLD, OLD.plusDays(1),
                tombstone, target.title(), source, OLD, OLD.plusDays(2), OLD.plusDays(2));
        tx.executeWithoutResult(status -> history.recordSnapshot(logs.findById(collision).orElseThrow()));
        var sourceSnapshot = snapshots(source, collision).getFirst();
        var targetSnapshot = snapshots(user, target.log()).getFirst();
        var sourceEvent = insertAnalyticsEvent(source);
        var targetEvent = insertAnalyticsEvent(user);
        String targetCode = pairingCode();
        String sourceCode = userCode(source);
        var configured = List.of(sourceExcluded ? sourceCode : "", targetExcluded ? targetCode : "");
        var service = pairingService(String.join(", ", configured));
        boolean excludedOrigin = sourceExcluded && !targetExcluded;

        tx.execute(status -> service.pair(targetCode, source, "isolated analytics merge"));
        assertThat(jdbc.queryForObject("""
                select excluded_origin_event from analytics_events where event_id = ?
                """, Boolean.class, sourceEvent)).isEqualTo(excludedOrigin);
        assertThat(jdbc.queryForObject("""
                select user_id is not distinct from cast(? as uuid) from analytics_events where event_id = ?
                """, Boolean.class, targetExcluded ? user : null, sourceEvent)).isTrue();
        assertThat(jdbc.queryForObject("""
                select user_id = ? and not excluded_origin_event from analytics_events where event_id = ?
                """, Boolean.class, user, targetEvent)).isTrue();
        assertThat(analyticsOriginCount(separate.log(), tombstone)).isEqualTo(excludedOrigin ? 2 : 0);
        assertThat(analyticsOriginCount(target.log(), collision)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from watch_logs where user_id = ? and id in (?, ?) and
                    (id <> ? or deleted_at is not null)
                """, Integer.class, user, separate.log(), tombstone, tombstone)).isEqualTo(2);
        var retained = snapshots(user, target.log()).stream().map(WatchLogHistoryDto::id).toList();
        assertThat(retained.containsAll(List.of(sourceSnapshot.id(), targetSnapshot.id()))).isTrue();

        if (excludedOrigin) {
            var third = mergeSourceUser();
            String thirdCode = userCode(third);
            tx.execute(status -> service.pair(thirdCode, user, "isolated analytics remerge"));
            assertThat(analyticsOriginCount(separate.log(), tombstone)).isEqualTo(2);
            assertThat(analyticsOriginCount(target.log(), collision)).isZero();
            assertThat(snapshots(third, target.log()).stream().map(WatchLogHistoryDto::id).toList().equals(retained))
                    .isTrue();
        }
    }

    @Test
    void analyticsOriginAndEventOwnershipRollBackWithFailedAccountMergeAndRetry() {
        var moved = restore(OLD, "source only");
        var source = mergeSourceUser();
        jdbc.update("update watch_logs set user_id = ? where id = ?", source, moved.log());
        var event = insertAnalyticsEvent(source);
        var service = pairingService(userCode(source));
        var targetCode = pairingCode();
        jdbc.execute("""
                create function fail_after_analytics_origin() returns trigger language plpgsql as $$
                begin
                    if not exists (select 1 from analytics_events where user_id = old.id and excluded_origin_event) then
                        raise exception 'analytics origin was missing before account deletion';
                    end if;
                    raise exception 'forced analytics merge rollback';
                end;
                $$
                """);
        jdbc.execute("""
                create trigger fail_after_analytics_origin before delete on users for each row
                execute function fail_after_analytics_origin()
                """);
        try {
            assertThatThrownBy(() -> tx.execute(status -> service.pair(targetCode, source, "isolated rollback")))
                    .hasStackTraceContaining("forced analytics merge rollback");
            assertThat(analyticsOriginCount(moved.log(), moved.log())).isZero();
            assertThat(jdbc.queryForObject("""
                    select user_id = ? and not excluded_origin_event from analytics_events where event_id = ?
                    """, Boolean.class, source, event)).isTrue();
            assertThat(jdbc.queryForObject("select user_id = ? from watch_logs where id = ?",
                    Boolean.class, source, moved.log())).isTrue();
        } finally {
            jdbc.execute("drop trigger fail_after_analytics_origin on users");
            jdbc.execute("drop function fail_after_analytics_origin()");
        }
        tx.execute(status -> service.pair(targetCode, source, "isolated retry"));
        tx.execute(status -> service.pair(targetCode, source, "isolated response retry"));
        assertThat(analyticsOriginCount(moved.log(), moved.log())).isOne();
        assertThat(jdbc.queryForObject("""
                select user_id is null and excluded_origin_event from analytics_events where event_id = ?
                """, Boolean.class, event)).isTrue();
    }

    private UUID insertAnalyticsEvent(UUID account) {
        var event = UUID.randomUUID();
        jdbc.update("""
                insert into analytics_events (event_id, user_id, session_id, event_name, platform, occurred_at)
                values (?, ?, ?, 'app_open', 'web', ?)
                """, event, account, UUID.randomUUID().toString(), OLD);
        return event;
    }

    private int analyticsOriginCount(UUID first, UUID second) {
        return jdbc.queryForObject("select count(*) from analytics_excluded_watch_logs where watch_log_id in (?, ?)",
                Integer.class, first, second);
    }

    private List<WatchLogHistoryDto> snapshots(UUID owner, UUID log) {
        return tx.execute(status -> history.list(log, owner, 200).stream().map(WatchLogHistoryDto::from).toList());
    }

    private int pendingForPair(UUID target, UUID source) {
        return jdbc.queryForObject("""
                select count(*) from sync_pending_changes where entity_type = 'log' and entity_id in (?, ?)
                """, Integer.class, target, source);
    }

    private UUID mergeSourceUser() {
        UUID source = UUID.randomUUID();
        jdbc.update("insert into users(id, pairing_code) values (?, ?)", source, source.toString().substring(0, 16));
        return source;
    }

    private String pairingCode() {
        return userCode(user);
    }

    private String userCode(UUID account) {
        return jdbc.queryForObject("select pairing_code from users where id = ?", String.class, account);
    }

    private AuthService pairingService() {
        return pairingService("");
    }

    private AuthService pairingService(String excludedCodes) {
        var repositories = new JpaRepositoryFactory(SharedEntityManagerCreator.createSharedEntityManager(factory.getObject()));
        return new AuthService(repositories.getRepository(com.watchlog.api.repo.UserRepository.class),
                repositories.getRepository(com.watchlog.api.repo.UserDeviceRepository.class), logs, history,
                repositories.getRepository(com.watchlog.api.repo.CommentRepository.class),
                repositories.getRepository(com.watchlog.api.repo.DiscussionReactionRepository.class),
                mock(AndroidReminderService.class), mock(RecommendationAccountStore.class), writes,
                new AnalyticsObservation(jdbc, excludedCodes, ""));
    }

    private SyncPushResponse mixedWriteRace(Row row,Runnable currentWrite) throws Exception {
        try (var blocker = dataSource.getConnection();var pool = Executors.newFixedThreadPool(2)) {
            blocker.setAutoCommit(false);
            try (var statement = blocker.prepareStatement("select id from watch_logs where id = ? for no key update")) {
                statement.setObject(1,row.log());
                try (var result=statement.executeQuery()) { assertThat(result.next()).isTrue(); }
            }
            try {
                var current = pool.submit(() -> tx.executeWithoutResult(status -> {currentWrite.run();logs.flush();}));
                awaitBlockedWriters(1);
                var delayed = pool.submit(() -> pushLog(row,OLD.plusDays(1),"late offline edit"));
                try { awaitBlockedWriters(2); }
                finally { blocker.commit(); }
                current.get(10,TimeUnit.SECONDS);
                return delayed.get(10,TimeUnit.SECONDS);
            } finally { blocker.rollback(); }
        }
    }

    private void awaitBlockedWriters(int minimum) throws InterruptedException {
        for (int i=0;i<100;i++) {
            int blocked=jdbc.queryForObject("select count(*) from pg_stat_activity where application_name = ? and wait_event_type = 'Lock'",Integer.class,SCHEMA);
            if (blocked>=minimum) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Did not reach the deterministic writer barrier");
    }

    @ParameterizedTest
    @ValueSource(strings = {"id-only", "local-alias", "pulled-id"})
    void firstBookSaveAndLostResponsePreserveExistingEditionOnBothDevices(String mode) {
        var canonical = UUID.randomUUID();
        var local = "local-alias".equals(mode) ? UUID.randomUUID() : canonical;
        var log = UUID.randomUUID();
        var isbn = switch (mode) {
            case "id-only" -> "9780439554930";
            case "local-alias" -> "9780140328721";
            default -> "9788983921987";
        };
        boolean sendsTitle = !"id-only".equals(mode);
        jdbc.update("""
                insert into titles (id, type, name, provider, provider_id, isbn13, author, publisher, year,
                                    pubdate, overview, poster_url, updated_at)
                values (?, 'book', 'First edition', 'NAVER', ?, ?, 'Original author', 'Original press', 2001,
                        '20010101', 'Original summary', 'https://example.org/original.jpg', ?)
                """, canonical, isbn, isbn, OLD);
        var before = jdbc.queryForObject("select to_jsonb(t)::text from titles t where id = ?", String.class, canonical);
        var cursor = readyCursor();
        var later = OLD.plusDays(1);
        var candidate = new SyncTitlePayload(TitleType.book, "New name", null, null, null, null, null,
                null, "Other author", null, null, isbn, null, "pulled-id".equals(mode) ? "KAKAO" : "GOOGLE_BOOKS",
                "pulled-id".equals(mode) ? isbn : "volume-" + local);
        var request = new SyncPushRequest(user, a.toString(), later, new SyncChanges(
                List.of(new SyncChange<>(log, "upsert", later, payload(local, "first book"))),
                sendsTitle ? List.of(new SyncChange<>(local, "upsert", later, candidate)) : List.of()));

        for (int attempt = 0; attempt < 2; attempt++) {
            var result = tx.execute(status -> sync.push(request, "en"));
            assertThat(result.rejected()).isEmpty();
            assertThat(result.accepted()).contains(log);
            if (sendsTitle) assertThat(result.accepted()).contains(local);
        }
        var delta = pull(cursor);
        assertThat(delta.changes().logs()).singleElement().satisfies(row -> {
            assertThat(row.id()).isEqualTo(log);
            assertThat(row.titleId()).isEqualTo(canonical);
        });
        assertThat(delta.changes().titles()).filteredOn(book -> book.id().equals(canonical)).singleElement()
                .satisfies(book -> {
                    assertThat(book.author()).isEqualTo("Original author");
                    assertThat(book.provider()).isEqualTo("NAVER");
                    assertThat(book.isbn13()).isEqualTo(isbn);
                });
        assertThat(jdbc.queryForObject("select to_jsonb(t)::text from titles t where id = ?", String.class, canonical))
                .isEqualTo(before);
        assertThat(jdbc.queryForObject("select count(*) from titles where isbn13 = ?", Integer.class, isbn)).isOne();
        assertThat(jdbc.queryForObject("select count(*) from watch_log_history where log_id = ?", Integer.class, log)).isOne();
    }

    @Test
    void missingBookIdRejectsOnlyThatLogWithoutInventingAnEdition() {
        var row = new Row(UUID.randomUUID(), UUID.randomUUID());
        var result = pushLog(row, OLD, "missing book");
        assertThat(result.accepted()).isEmpty();
        assertThat(result.rejected()).containsExactly(new SyncReject(row.log(), "title_missing"));
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where id = ?", Integer.class, row.log())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from titles where id = ?", Integer.class, row.title())).isZero();
    }

    @Test
    void originalTitleRequestIsAnIdempotentReplayAfterTmdbHydratedItsMetadata() {
        var tmdb = mock(com.watchlog.api.tmdb.TmdbClient.class);
        var title = UUID.randomUUID();
        String provider = "isolated-"+title;
        when(tmdb.fetchDetails(TitleType.movie,provider,"ko")).thenReturn(new com.watchlog.api.tmdb.TmdbClient.Snapshot(
                TitleType.movie,"Hydrated name",2026,"Hydrated overview","https://images.invalid/poster",List.of("Drama"),List.of("Director"),List.of("Cast")));
        var service = new SyncService(titles,logs,history,tmdb,new SyncDeliveryStore(jdbc),writes);
        var payload = new SyncTitlePayload(TitleType.movie,"Original offline name",2000,null,null,null,
                "Original overview",null,null,null,null,null,null,"TMDB",provider);
        var request = new SyncPushRequest(user,a.toString(),OLD,new SyncChanges(List.of(),
                List.of(new SyncChange<>(title,"upsert",OLD,payload))));
        assertThat(tx.execute(status -> service.push(request,"ko")).accepted()).contains(title);
        readyCursor();
        assertThat(tx.execute(status -> service.push(request,"ko")).accepted()).contains(title);
        assertThat(jdbc.queryForObject("select name from titles where id = ?",String.class,title)).isEqualTo("Hydrated name");
        assertThat(jdbc.queryForObject("select year from titles where id = ?",Integer.class,title)).isEqualTo(2026);
        assertThat(jdbc.queryForObject("select overview from titles where id = ?",String.class,title)).isEqualTo("Hydrated overview");
        assertThat(jdbc.queryForObject("select count(*) from sync_pending_changes where entity_id = ?",Integer.class,title)).isZero();
        verify(tmdb,times(1)).fetchDetails(TitleType.movie,provider,"ko");
    }

    @Test
    void networkHydrationForOneAccountDoesNotLockUnrelatedAccountsCatalogPush() throws Exception {
        var tmdb = mock(com.watchlog.api.tmdb.TmdbClient.class);
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        String provider = "isolated-network-"+UUID.randomUUID();
        when(tmdb.fetchDetails(TitleType.movie,provider,"ko")).thenAnswer(invocation -> {
            entered.countDown();
            assertThat(release.await(10,TimeUnit.SECONDS)).isTrue();
            return new com.watchlog.api.tmdb.TmdbClient.Snapshot(TitleType.movie,"Hydrated",2026,null,null,null,List.of("Director"),null);
        });
        var service = new SyncService(titles,logs,history,tmdb,new SyncDeliveryStore(jdbc),writes);
        var title = UUID.randomUUID();
        var request = new SyncPushRequest(user,a.toString(),OLD,new SyncChanges(List.of(),
                List.of(new SyncChange<>(title,"upsert",OLD,new SyncTitlePayload(TitleType.movie,"Waiting",null,null,null,null,
                        null,null,null,null,null,null,null,"TMDB",provider)))));
        UUID other = UUID.randomUUID();
        jdbc.update("insert into users(id,pairing_code) values (?,?)",other,other.toString().substring(0,16));
        try (var pool = Executors.newFixedThreadPool(2)) {
            var waiting = pool.submit(() -> tx.execute(status -> service.push(request,"ko")));
            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();
            var otherId = UUID.randomUUID();
            var otherRequest = new SyncPushRequest(other,null,OLD,new SyncChanges(List.of(),
                    List.of(new SyncChange<>(otherId,"upsert",OLD,new SyncTitlePayload(TitleType.movie,"Unrelated",null,null,null,null,
                            null,null,null,null,null,null,null,"LOCAL",otherId.toString())))));
            try {
                var independent = pool.submit(() -> tx.execute(status -> sync.push(otherRequest,"ko")));
                assertThat(independent.get(2,TimeUnit.SECONDS).accepted()).contains(otherId);
            } finally { release.countDown(); }
            assertThat(waiting.get(10,TimeUnit.SECONDS).accepted()).contains(title);
        } finally { release.countDown(); }
    }

    static Stream<Arguments> activeLogPages() {
        return Stream.of(
                Arguments.of(null,false,null,50),
                Arguments.of("Netflix",false,null,50),
                Arguments.of("Netflix, Disney+",false,null,50),
                Arguments.of(null,true,null,100),
                Arguments.of("Netflix",true,null,50),
                Arguments.of("Netflix, Disney+",true,null,50),
                Arguments.of("Netflix, Disney+",false,"book",50),
                Arguments.of("Netflix, Disney+",true,"video",500));
    }

    @ParameterizedTest(name="active cursor ott={0}, history={1}, type={2}, limit={3}")
    @MethodSource("activeLogPages")
    void listsAndCursorPagesExcludeDeletedRowsBeforeApplyingTheirLimits(String ott,boolean byHistory,String type,int limit) {
        var fixture = seedMixedListRows();
        Comparator<ListRow> ordering = Comparator.comparing((ListRow row) -> byHistory ? row.updated() : row.watched())
                .thenComparing(ListRow::id).reversed();
        var expected = fixture.stream().filter(row -> !row.deleted())
                .filter(row -> ott == null || List.of(ott.split(",\\s*")).contains(row.ott()))
                .filter(row -> type == null || (type.equals("book") ? row.book() : !row.book()))
                .sorted(ordering).map(ListRow::id).toList();
        var service = new LogService(logs,new TitleService(titles,null),history,writes);
        // Array endpoint shares these SQL branches, but intentionally remains capped at 100.
        if (type == null) {
            var array = tx.execute(status -> service.list(null,null,null,ott,null,null,null,100,user,byHistory));
            assertThat(array).extracting(com.watchlog.api.domain.WatchLogEntity::getId)
                    .containsExactlyElementsOf(expected.subList(0,Math.min(100,expected.size())));
            assertThat(array).allSatisfy(row -> {
                assertThat(row.getDeletedAt()).isNull();
                assertThat(row.getUserId()).isEqualTo(user);
            });
        }
        var received = new ArrayList<UUID>();
        String cursor = null;
        int pageCount = 0;
        do {
            String requested = cursor;
            var page = tx.execute(status -> service.listPage(null,null,null,ott,null,null,null,limit,user,byHistory,type,requested));
            var ids = page.items().stream().map(com.watchlog.api.domain.WatchLogEntity::getId).toList();
            assertThat(ids).hasSizeLessThanOrEqualTo(Math.min(100,limit));
            assertThat(ids).containsExactlyElementsOf(expected.subList(received.size(),Math.min(expected.size(),received.size()+Math.min(100,limit))));
            assertThat(page.items()).allSatisfy(row -> assertThat(row.getDeletedAt()).isNull());
            received.addAll(ids);
            cursor = page.nextCursor();
            if (cursor != null) assertThat(cursor).isNotEqualTo(requested);
            assertThat(++pageCount).isLessThan(10);
        } while (cursor != null);
        assertThat(received).containsExactlyElementsOf(expected).doesNotHaveDuplicates();
        assertThat(pageCount).isEqualTo((expected.size()+Math.min(100,limit)-1)/Math.min(100,limit));
    }

    @Test
    void deletedOnlyListsAreEmptyAndDoNotMintAnExtraCursorInEitherOttBranch() {
        var fixture = seedMixedListRows();
        jdbc.update("update watch_logs set deleted_at = updated_at where user_id = ?",user);
        var service = new LogService(logs,new TitleService(titles,null),history,writes);
        for (String ott : new String[]{null,"Netflix","Netflix, Disney+"}) {
            var array = tx.execute(status -> service.list(null,null,null,ott,null,null,null,100,user,true));
            var page = tx.execute(status -> service.listPage(null,null,null,ott,null,null,null,50,user,true,null,null));
            assertThat(array).isEmpty();
            assertThat(page.items()).isEmpty();
            assertThat(page.nextCursor()).isNull();
        }
        assertThat(jdbc.queryForObject("select count(*) from watch_logs where user_id = ?",Integer.class,user)).isEqualTo(fixture.size());
    }

    @Test
    void hidingDeletedRowsFromListsKeepsTheirIncrementalSyncTombstones() {
        var row = restore(OLD,"active before delete");
        jdbc.update("update watch_logs set ott = 'Netflix' where id = ?",row.log());
        var cursor = readyCursor();
        var deletion = OLD.plusDays(1);
        var request = new SyncPushRequest(user,a.toString(),deletion,new SyncChanges(
                List.of(new SyncChange<>(row.log(),"delete",deletion,null)),List.of()));
        assertThat(tx.execute(status -> sync.push(request,"ko")).accepted()).contains(row.log());
        var service = new LogService(logs,new TitleService(titles,null),history,writes);
        var array = tx.execute(status -> service.list(null,null,null,null,null,null,null,100,user,false));
        assertThat(array).isEmpty();
        assertThat(tx.execute(status -> service.listPage(null,null,null,"Netflix, Disney+",null,null,null,50,user,true,null,null)).items()).isEmpty();
        var delta = pull(cursor);
        assertThat(delta.changes().logs()).filteredOn(r -> r.id().equals(row.log())).singleElement()
                .satisfies(r -> assertThat(r.deletedAt()).isEqualTo(deletion));
        var acknowledged = pull(delta.serverTime());
        assertThat(acknowledged.changes().logs()).isEmpty();
        var legacy = tx.execute(status -> logs.findUserChangesAfter(user,OLD));
        assertThat(legacy).extracting(com.watchlog.api.domain.WatchLogEntity::getId).contains(row.log());
        // A legitimate same-ID restore may be newer within the same millisecond.
        var restoredAt = deletion.plusNanos(1_000);
        assertThat(pushLog(row,restoredAt,"restored one microsecond later").accepted()).contains(row.log());
        assertThat(pull(acknowledged.serverTime()).changes().logs()).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo(row.log());
            assertThat(r.updatedAt()).isEqualTo(restoredAt);
            assertThat(r.deletedAt()).isNull();
        });
    }

    @Test
    void olderRestoredRecordMayShareATitleWithANewerTombstoneButOnlyTheLiveRowIsListed() {
        var old = restore(OLD,"later deleted");
        var cursor = readyCursor();
        var deletion = OLD.plusDays(1);
        var request = new SyncPushRequest(user,a.toString(),deletion,new SyncChanges(
                List.of(new SyncChange<>(old.log(),"delete",deletion,null)),List.of()));
        assertThat(tx.execute(status -> sync.push(request,"ko")).accepted()).contains(old.log());
        var restored = new Row(old.title(),UUID.randomUUID());
        assertThat(pushLog(restored,OLD.minusYears(1),"older restored active record").accepted()).contains(restored.log());
        var delta = pull(cursor);
        assertThat(delta.changes().logs()).extracting(SyncLogDto::id).containsExactly(old.log(),restored.log());
        assertThat(delta.changes().logs().getFirst().deletedAt()).isEqualTo(deletion);
        var service = new LogService(logs,new TitleService(titles,null),history,writes);
        var array = tx.execute(status -> service.list(null,null,null,null,null,null,null,100,user,true));
        assertThat(array).extracting(com.watchlog.api.domain.WatchLogEntity::getId).containsExactly(restored.log());
    }

    private List<ListRow> seedMixedListRows() {
        var rows = new ArrayList<ListRow>();
        var titleBatch = new ArrayList<Object[]>();
        var logBatch = new ArrayList<Object[]>();
        long namespace = UUID.randomUUID().getMostSignificantBits();
        for (int i=1;i<=226;i++) {
            var id = new UUID(namespace,i);
            var title = UUID.randomUUID();
            boolean book = i%2 != 0;
            String ott = i==226 ? "Hulu" : book ? "Disney+" : "Netflix";
            var watched = OLD.plusDays(i%4);
            var updated = OLD.plusDays((i+1)%5);
            boolean deleted = i%3==0;
            rows.add(new ListRow(id,ott,book,deleted,watched,updated));
            titleBatch.add(new Object[]{title,book ? "book" : "movie","Isolated list "+i,OLD});
            logBatch.add(new Object[]{id,title,user,book ? "IN_PROGRESS" : "DONE",ott,watched,updated,deleted ? updated.plusDays(1) : null});
        }
        tx.executeWithoutResult(status -> {
            jdbc.batchUpdate("insert into titles(id,type,name,updated_at) values (?,?,?,?)",titleBatch);
            jdbc.batchUpdate("insert into watch_logs(id,title_id,user_id,status,ott,watched_at,updated_at,deleted_at) values (?,?,?,?,?,?,?,?)",logBatch);
            var otherTitle = UUID.randomUUID();
            jdbc.update("insert into titles(id,type,name,updated_at) values (?,'movie','Other account fixture',?)",otherTitle,OLD);
            jdbc.update("insert into watch_logs(id,title_id,user_id,status,ott,watched_at,updated_at) values (?,?,?,'DONE','Netflix',?,?)",
                    UUID.randomUUID(),otherTitle,UUID.randomUUID(),OLD,OLD);
        });
        return rows;
    }

    private record ListRow(UUID id,String ott,boolean book,boolean deleted,OffsetDateTime watched,OffsetDateTime updated) {}

    private SyncPullResponse pull(OffsetDateTime cursor) {
        return tx.execute(status -> sync.pull(cursor,user,b));
    }

    private OffsetDateTime readyCursor() {
        return pull(pull(null).serverTime()).serverTime();
    }

    private Row restore(OffsetDateTime at,String note) {
        var row = new Row(UUID.randomUUID(),UUID.randomUUID());
        var titlePayload = new SyncTitlePayload(TitleType.movie,"Isolated "+row.title(),null,null,null,null,
                null,null,null,null,null,null,null,"LOCAL",row.title().toString());
        var request = new SyncPushRequest(user,a.toString(),at,new SyncChanges(
                List.of(new SyncChange<>(row.log(),"upsert",at,payload(row.title(),note))),
                List.of(new SyncChange<>(row.title(),"upsert",at,titlePayload))));
        assertThat(tx.execute(status -> sync.push(request,"ko")).accepted()).contains(row.title(),row.log());
        return row;
    }

    private SyncPushResponse pushLog(Row row,OffsetDateTime at,String note) {
        return tx.execute(status -> sync.push(logRequest(row,at,note),"ko"));
    }

    private SyncPushRequest logRequest(Row row,OffsetDateTime at,String note) {
        return new SyncPushRequest(user,a.toString(),at,new SyncChanges(
                List.of(new SyncChange<>(row.log(),"upsert",at,payload(row.title(),note))),List.of()));
    }

    private SyncLogPayload payload(UUID title,String note) {
        return new SyncLogPayload(title,Status.DONE,null,note,false,null,null,null,null,null,null,OLD,null,null,null,null);
    }

    private SyncPushResponse pushLogFields(Row row, UUID id, OffsetDateTime at, String json) {
        var mapper = new ObjectMapper();
        var fields = (ObjectNode) mapper.readTree(json);
        fields.put("titleId", row.title().toString()).put("status", "DONE");
        var payload = mapper.treeToValue(fields, SyncLogPayload.class);
        var change = new SyncChange<>(id, "upsert", at, payload);
        var request = new SyncPushRequest(user, a.toString(), at, new SyncChanges(List.of(change), List.of()));
        return tx.execute(status -> sync.push(request, "ko"));
    }

    private record Row(UUID title,UUID log) {}
}
