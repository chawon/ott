package com.watchlog.api.service;

import java.time.OffsetDateTime;

final class DatabaseTime {
    private DatabaseTime() {}

    static OffsetDateTime rounded(OffsetDateTime value) {
        if (value == null) return null;
        long micros = (value.getNano() + 500L) / 1000L;
        return micros == 1_000_000 ? value.withNano(0).plusSeconds(1) : value.withNano((int) micros * 1000);
    }
}
