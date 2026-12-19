package com.watchlog.api.book;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;

@Component
public class OpenLibraryClient {
    private final RestClient rest;

    @Autowired
    public OpenLibraryClient(@Value("${open-library.base-url:https://openlibrary.org}") String baseUrl) {
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3)).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.rest = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    OpenLibraryClient(RestClient rest) {
        this.rest = rest;
    }

    public List<Work> weekly(int limit) {
        var response = rest.get().uri("/trending/weekly.json?limit={limit}", limit)
                .header(HttpHeaders.USER_AGENT, "ottline/1.0 (https://ottline.app; contact@ottline.app)")
                .retrieve().body(JsonNode.class);
        if (response == null) return List.of();
        var works = new LinkedHashSet<Work>();
        for (var row : response.path("works")) {
            String title = row.path("title").asString("").strip();
            String author = row.path("author_name").path(0).asString("").strip();
            var editions = new LinkedHashSet<String>();
            var isbn = row.path("isbn");
            for (var value : isbn.isArray() ? isbn : List.of(isbn)) {
                var id = BookIsbn.parse(value.asString("")).isbn13();
                if (id != null) editions.add(id);
            }
            // An Open Library work can list many editions; never choose one by array order.
            if (editions.size() > 1) continue;
            if (editions.isEmpty() && (title.isEmpty() || author.isEmpty())) continue;
            works.add(new Work(title, author, editions.isEmpty() ? null : editions.getFirst()));
            if (works.size() == limit) break;
        }
        return List.copyOf(works);
    }

    public record Work(String title, String author, String isbn13) {}
}
