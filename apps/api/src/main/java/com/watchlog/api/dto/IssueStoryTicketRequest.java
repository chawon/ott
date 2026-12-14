package com.watchlog.api.dto;

import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.UUID;

public record IssueStoryTicketRequest(
        @NotNull UUID logId,
        @NotNull OffsetDateTime sourceUpdatedAt,
        Options options
) {
    public record Options(
            Boolean includeRating,
            Boolean includeNote,
            Boolean includeProfile,
            Boolean includePlace,
            Boolean includeOccasion
    ) {
        public static Options resolve(Options options) {
            if (options == null) return new Options(true, false, false, false, false);
            return new Options(
                    !Boolean.FALSE.equals(options.includeRating),
                    Boolean.TRUE.equals(options.includeNote),
                    Boolean.TRUE.equals(options.includeProfile),
                    Boolean.TRUE.equals(options.includePlace),
                    Boolean.TRUE.equals(options.includeOccasion)
            );
        }

        public int disclosureFlags() {
            return (includeRating ? 1 : 0)
                    | (includeNote ? 2 : 0)
                    | (includeProfile ? 4 : 0)
                    | (includePlace ? 8 : 0)
                    | (includeOccasion ? 16 : 0);
        }
    }
}
