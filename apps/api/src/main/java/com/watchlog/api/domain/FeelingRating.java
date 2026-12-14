package com.watchlog.api.domain;

import java.math.BigDecimal;

public final class FeelingRating {
    private static final BigDecimal TOP_THRESHOLD = BigDecimal.valueOf(4.5);

    private FeelingRating() {}

    public static Integer displayBucket(BigDecimal rating) {
        if (rating == null || rating.signum() <= 0 || rating.compareTo(BigDecimal.valueOf(5)) > 0) return null;
        if (rating.compareTo(TOP_THRESHOLD) >= 0) return 5;
        return rating.compareTo(BigDecimal.valueOf(3)) >= 0 ? 3 : 1;
    }
}
