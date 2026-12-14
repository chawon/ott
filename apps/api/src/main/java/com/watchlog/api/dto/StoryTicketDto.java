package com.watchlog.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.watchlog.api.domain.Occasion;
import com.watchlog.api.domain.Place;
import com.watchlog.api.domain.Status;
import com.watchlog.api.domain.TitleType;

import java.time.LocalDate;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

@JsonInclude(NON_NULL)
public record StoryTicketDto(
        Title title,
        Status status,
        LocalDate watchedOn,
        String ott,
        Integer seasonNumber,
        Integer episodeNumber,
        Integer rating,
        String note,
        String nickname,
        String personaKey,
        Place place,
        Occasion occasion
) {
    @JsonInclude(NON_NULL)
    public record Title(String name, TitleType type, Integer year, String posterUrl,
                        String provider, String providerId, String author, String publisher, String isbn13) {}

    @JsonInclude(NON_NULL)
    public record Preview(PreviewTitle title, Status status, String ott) {}

    @JsonInclude(NON_NULL)
    public record PreviewTitle(String name, TitleType type, Integer year, String posterUrl) {}
}
