package com.watchlog.api.dto;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record ReportDeliveryDto(Type reportType, LocalDate reportDate, State state, String status, OffsetDateTime updatedAt) {
    public enum Type { DAILY, WEEKLY }

    public enum State { NOT_ATTEMPTED, PENDING, SENT, FAILED_BEFORE_SEND, DELIVERY_UNKNOWN }

    public record Snapshot(State state, OffsetDateTime updatedAt) {}
}
