package com.watchlog.api.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.watchlog.api.domain.TitleType;

public record TitleSearchItemDto(
        String provider,
        String providerId,
        TitleType type,
        String name,
        Integer year,
        String posterUrl,
        String overview,
        String author,
        String publisher,
        String isbn10,
        String isbn13,
        String pubdate,
        java.util.UUID titleId,
        String sourceUrl,
        @JsonInclude(JsonInclude.Include.NON_NULL) TmdbSeasonDto latestSeason
) {
    public TitleSearchItemDto(String provider, String providerId, TitleType type, String name, Integer year,
                              String posterUrl, String overview, String author, String publisher,
                              String isbn10, String isbn13, String pubdate, java.util.UUID titleId, String sourceUrl) {
        this(provider, providerId, type, name, year, posterUrl, overview, author, publisher,
                isbn10, isbn13, pubdate, titleId, sourceUrl, null);
    }

    public TitleSearchItemDto(String provider, String providerId, TitleType type, String name, Integer year,
                              String posterUrl, String overview, String author, String publisher,
                              String isbn10, String isbn13, String pubdate, java.util.UUID titleId) {
        this(provider, providerId, type, name, year, posterUrl, overview, author, publisher,
                isbn10, isbn13, pubdate, titleId, null);
    }

    public TitleSearchItemDto(String provider, String providerId, TitleType type, String name, Integer year,
                              String posterUrl, String overview, String author, String publisher,
                              String isbn10, String isbn13, String pubdate) {
        this(provider, providerId, type, name, year, posterUrl, overview, author, publisher,
                isbn10, isbn13, pubdate, null, null);
    }
}
