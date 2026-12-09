package com.watchlog.api.dto;

import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.domain.WatchLogEntity;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatGptTimelineLogDtoTest {
    @ParameterizedTest
    @CsvSource(nullValues = "null", value = {
            "null,null", "-1.0,null", "0.0,null", "0.1,1", "2.99,1",
            "3.0,3", "4.49,3", "4.5,5", "5.0,5", "5.01,null"
    })
    void serializesTheFeelingBucketAtTheExactBoundaries(String rating, Integer expected) {
        var title = new TitleEntity(UUID.randomUUID(), TitleType.movie, "Feeling boundary");
        var log = new WatchLogEntity(UUID.randomUUID(), title, Status.DONE);
        log.setRating(rating == null ? null : new BigDecimal(rating));

        JsonNode result = new ObjectMapper().valueToTree(ChatGptTimelineLogDto.from(log));
        if (expected == null) {
            assertThat(result.path("rating").isNull()).isTrue();
        } else {
            assertThat(result.path("rating").intValue()).isEqualTo(expected);
        }
    }
}
