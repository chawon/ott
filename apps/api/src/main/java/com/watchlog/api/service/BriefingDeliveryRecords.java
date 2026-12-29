package com.watchlog.api.service;

import com.watchlog.api.dto.ReportDeliveryDto;
import com.watchlog.api.dto.ReportDeliveryDto.Snapshot;
import com.watchlog.api.dto.ReportDeliveryDto.State;
import com.watchlog.api.dto.ReportDeliveryDto.Type;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.function.Supplier;

import static com.watchlog.api.dto.ReportDeliveryDto.State.DELIVERY_UNKNOWN;
import static com.watchlog.api.dto.ReportDeliveryDto.State.FAILED_BEFORE_SEND;
import static com.watchlog.api.dto.ReportDeliveryDto.State.PENDING;
import static com.watchlog.api.dto.ReportDeliveryDto.State.SENT;

@Service
class BriefingDeliveryRecords {
    private static final String FIND = """
            select state, attempt, updated_at, updated_at <= clock_timestamp() - interval '2 minutes' as expired
            from admin_briefing_deliveries where report_type = ? and report_date = ?
            """;

    private final JdbcTemplate jdbc;

    BriefingDeliveryRecords(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Snapshot snapshot(Key key) {
        var current = find(key, false);
        return current == null ? new Snapshot(State.NOT_ATTEMPTED, null)
                : new Snapshot(current.visibleState(), current.updatedAt());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Reservation reserve(Key key, boolean manual, boolean force) {
        var observed = find(key, false);
        if (observed == null) {
            int inserted = jdbc.update("""
                    insert into admin_briefing_deliveries (report_type, report_date, state, attempt) values (?, ?, 'PENDING', 1)
                    on conflict (report_type, report_date) do nothing
                    """, key.type().name(), key.date());
            if (inserted == 1) return new Attempt(key, 1);
        } else if (!observed.stalePending() && !canRetry(observed.state(), manual, force)) {
            return new Existing(result(key, observed, false));
        }

        var current = find(key, true);
        if (current.stalePending()) current = update(key, current.attempt(), DELIVERY_UNKNOWN);
        if (observed != null && current.attempt() == observed.attempt() && canRetry(current.state(), manual, force)) {
            int attempt = current.attempt() + 1;
            update(key, attempt, PENDING);
            return new Attempt(key, attempt);
        }
        return new Existing(result(key, current, false));
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ReportDeliveryDto complete(Attempt attempt, Supplier<State> transmit) {
        var key = attempt.key();
        var current = find(key, true);
        if (current.attempt() != attempt.number() || current.state() != PENDING) return result(key, current, false);
        if (current.stalePending()) return result(key, update(key, attempt.number(), DELIVERY_UNKNOWN), false);

        // The committed reservation survives a crash. The row lock prevents a force request from overtaking a live send.
        var state = transmit.get();
        return result(key, update(key, attempt.number(), state), true);
    }

    private static boolean canRetry(State state, boolean manual, boolean force) {
        return manual && (state == FAILED_BEFORE_SEND || (force && (state == SENT || state == DELIVERY_UNKNOWN)));
    }

    private Row find(Key key, boolean lock) {
        return jdbc.query(FIND + (lock ? " for update" : ""), (row, index) -> new Row(
                State.valueOf(row.getString("state")), row.getInt("attempt"),
                row.getObject("updated_at", OffsetDateTime.class), row.getBoolean("expired")), key.type().name(), key.date())
                .stream().findFirst().orElse(null);
    }

    private Row update(Key key, int attempt, State state) {
        var updatedAt = jdbc.queryForObject("""
                update admin_briefing_deliveries set state = ?, attempt = ?, updated_at = clock_timestamp()
                where report_type = ? and report_date = ? returning updated_at
                """, (row, index) -> row.getObject("updated_at", OffsetDateTime.class), state.name(), attempt,
                key.type().name(), key.date());
        return new Row(state, attempt, updatedAt, false);
    }

    private static ReportDeliveryDto result(Key key, Row row, boolean completed) {
        var state = row.visibleState();
        String status = switch (state) {
            case PENDING -> "pending";
            case SENT -> completed ? "sent" : "already_sent";
            case FAILED_BEFORE_SEND -> "failed_before_send";
            case DELIVERY_UNKNOWN -> "delivery_unknown_check_channel";
            case NOT_ATTEMPTED -> throw new IllegalStateException("Missing briefing reservation");
        };
        return new ReportDeliveryDto(key.type(), key.date(), state, status, row.updatedAt());
    }

    record Key(Type type, LocalDate date) {}

    sealed interface Reservation permits Attempt, Existing {}

    record Attempt(Key key, int number) implements Reservation {}

    record Existing(ReportDeliveryDto result) implements Reservation {}

    private record Row(State state, int attempt, OffsetDateTime storedAt, boolean expired) {
        boolean stalePending() {
            return state == PENDING && expired;
        }

        State visibleState() {
            return stalePending() ? DELIVERY_UNKNOWN : state;
        }

        OffsetDateTime updatedAt() {
            return storedAt.atZoneSameInstant(AdminAnalyticsWindow.KST).toOffsetDateTime();
        }
    }
}
