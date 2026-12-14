package com.watchlog.api.service;

import com.watchlog.api.book.BookIsbn;
import com.watchlog.api.domain.TitleEntity;
import com.watchlog.api.domain.TitleType;
import com.watchlog.api.dto.StoryTicketDto;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class StoryTicketCatalog {
    private static final Set<String> VIDEO_PLATFORMS = Set.of(
            "netflix", "넷플릭스", "tving", "티빙", "coupang play", "쿠팡플레이", "쿠팡 플레이",
            "disney+", "디즈니+", "디즈니플러스", "wavve", "웨이브", "watcha", "왓챠",
            "apple tv+", "애플tv+", "애플 tv+", "prime video", "프라임비디오", "프라임 비디오"
    );
    private static final Set<String> BOOK_PLATFORMS = Set.of(
            "교보문고", "알라딘", "yes24", "예스24", "리디", "리디북스", "밀리의 서재",
            "kindle", "google books", "google play books", "apple books"
    );
    private static final Pattern VOLUME_ID = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern TMDB_COVER = Pattern.compile("/t/p/(?:w[0-9]+|original)/[A-Za-z0-9_.-]+");
    private static final String KAKAO_COVER_HOST = "t1.daumcdn.net";
    private static final Pattern KAKAO_COVER = Pattern.compile("/lbook/image/[0-9]+");
    private static final Pattern KAKAO_THUMBNAIL_HOST = Pattern.compile("search[0-9]+\\.kakaocdn\\.net");
    private static final Pattern KAKAO_THUMBNAIL_PATH = Pattern.compile("/thumb/R[0-9]+x[0-9]+(?:\\.q[0-9]+)?/?");
    private static final Pattern NAVER_COVER = Pattern.compile("/(?:cover/|main_)[A-Za-z0-9_./-]+");
    private static final Pattern COVER_TIMESTAMP = Pattern.compile("[0-9]+");

    private StoryTicketCatalog() {}

    static StoryTicketDto.Title snapshotTitle(TitleEntity title) {
        boolean book = title.getType() == TitleType.book;
        String provider = title.getProvider();
        String publicId = publicId(provider, title.getProviderId(), book);
        return new StoryTicketDto.Title(title.getName(), title.getType(), title.getYear(), poster(title.getPosterUrl()),
                publicId == null ? null : provider, publicId, book ? title.getAuthor() : null,
                book ? title.getPublisher() : null, book ? BookIsbn.parse(title.getIsbn13()).isbn13() : null);
    }

    static String previewPlatform(TitleType type, String ott) {
        if (ott == null) return null;
        var allowed = type == TitleType.book ? BOOK_PLATFORMS : VIDEO_PLATFORMS;
        String label = ott.trim();
        return allowed.contains(label.toLowerCase(Locale.ROOT)) ? label : null;
    }

    private static String publicId(String provider, String id, boolean book) {
        if (provider == null || id == null) return null;
        return switch (provider) {
            case "TMDB" -> !book && id.matches("[1-9][0-9]{0,11}") ? id : null;
            case "GOOGLE_BOOKS" -> book && VOLUME_ID.matcher(id).matches() ? id : null;
            case "NAVER", "KAKAO" -> book && id.matches("(?:[0-9]{13}|[0-9]{9}[0-9X])")
                    && BookIsbn.parse(id).isbn13() != null ? id : null;
            default -> null;
        };
    }

    private static String poster(String raw) {
        if (raw == null || raw.length() > 2048) return null;
        try {
            var uri = coverUri(raw);
            if (uri == null) return null;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            String path = uri.getRawPath();
            return switch (host) {
                case "image.tmdb.org" -> TMDB_COVER.matcher(path).matches() ? "https://" + host + path : null;
                case KAKAO_COVER_HOST -> kakaoCover(uri);
                case "bookthumb-phinf.pstatic.net", "shopping-phinf.pstatic.net" ->
                        NAVER_COVER.matcher(path).matches() ? "https://" + host + path : null;
                case "books.google.com" -> googleCover(path, uri.getRawQuery());
                default -> kakaoThumbnailCover(uri, host);
            };
        } catch (IllegalArgumentException invalidUri) {
            return null;
        }
    }

    private static URI coverUri(String raw) {
        var uri = URI.create(raw).normalize();
        boolean webScheme = "https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme());
        return webScheme && uri.getHost() != null && uri.getRawUserInfo() == null && uri.getPort() == -1
                ? uri : null;
    }

    private static String googleCover(String path, String query) {
        if (!"/books/content".equals(path)) return null;
        String id = verifiedParameter(query, "id=", VOLUME_ID);
        return id == null ? null : "https://books.google.com/books/content?id=" + id + "&printsec=frontcover&img=1&zoom=1";
    }

    private static String kakaoThumbnailCover(URI thumbnail, String host) {
        String query = thumbnail.getRawQuery();
        if (query == null || !KAKAO_THUMBNAIL_HOST.matcher(host).matches()
                || !KAKAO_THUMBNAIL_PATH.matcher(thumbnail.getRawPath()).matches()) return null;

        String prefix = "fname=";
        for (String part : query.split("&")) {
            if (!part.startsWith(prefix)) continue;
            String filename = URLDecoder.decode(part.substring(prefix.length()), StandardCharsets.UTF_8);
            var original = coverUri(filename);
            return original != null && KAKAO_COVER_HOST.equalsIgnoreCase(original.getHost()) ? kakaoCover(original) : null;
        }
        return null;
    }

    private static String kakaoCover(URI original) {
        String path = original.getRawPath();
        if (!KAKAO_COVER.matcher(path).matches()) return null;
        String timestamp = verifiedParameter(original.getRawQuery(), "timestamp=", COVER_TIMESTAMP);
        return "https://" + KAKAO_COVER_HOST + path + (timestamp == null ? "" : "?timestamp=" + timestamp);
    }

    private static String verifiedParameter(String query, String prefix, Pattern valuePattern) {
        if (query == null) return null;
        for (String part : query.split("&")) {
            if (!part.startsWith(prefix)) continue;
            String value = part.substring(prefix.length());
            if (valuePattern.matcher(value).matches()) return value;
        }
        return null;
    }
}
