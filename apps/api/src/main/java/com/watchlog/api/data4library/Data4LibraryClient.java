package com.watchlog.api.data4library;

import com.watchlog.api.book.BookIsbn;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

@Component
public class Data4LibraryClient {

    private final RestClient restClient;
    private final RestClient loansClient;
    private final Data4LibraryProperties properties;

    public Data4LibraryClient(
            @Qualifier("data4LibraryRestClient") RestClient restClient,
            @Qualifier("data4LibraryLoansRestClient") RestClient loansClient,
            Data4LibraryProperties properties
    ) {
        this.restClient = restClient;
        this.loansClient = loansClient;
        this.properties = properties;
    }

    /** A completed 30-day period, nationwide adult loans. The ranking is never a source of covers. */
    public List<String> popularIsbns(LocalDate today, int limit) {
        if (!properties.configured()) return List.of();
        try {
            var root = loansClient.get().uri(builder -> builder.path("/api/loanItemSrch")
                    .queryParam("authKey", "{authKey}").queryParam("format", "json")
                    .queryParam("startDt", today.minusDays(30)).queryParam("endDt", today.minusDays(1))
                    .queryParam("from_age", 20).queryParam("to_age", 99)
                    .queryParam("pageNo", 1).queryParam("pageSize", limit)
                    .build(properties.authKey())).retrieve().body(JsonNode.class);
            if (root == null) return List.of();
            var isbns = new LinkedHashSet<String>();
            for (var row : root.path("response").path("docs")) {
                String isbn = row.path("doc").path("isbn13").asString("").trim().replace("-", "");
                if (isbn.equals(BookIsbn.parse(isbn).isbn13())) isbns.add(isbn);
                if (isbns.size() == limit) break;
            }
            return List.copyOf(isbns);
        } catch (RestClientException unavailable) {
            // The upstream URL includes a credential. Do not propagate the request or its cause.
            throw new Data4LibraryUnavailableException("Popular loans are unavailable");
        }
    }

    public Optional<String> fetchKdcCode(String isbn13) {
        if (!properties.configured()) {
            throw new Data4LibraryUnavailableException("Data4Library credentials are missing");
        }

        var uri = UriComponentsBuilder.fromPath("/api/srchDtlList")
                .queryParam("authKey", properties.authKey())
                .queryParam("isbn13", isbn13)
                .queryParam("loaninfoYN", "N")
                .queryParam("format", "json")
                .build()
                .toUriString();

        try {
            JsonNode response = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(JsonNode.class);
            return parseKdcCode(response);
        } catch (RestClientException exception) {
            throw new Data4LibraryUnavailableException(
                    "Data4Library is temporarily unavailable",
                    exception
            );
        }
    }

    static Optional<String> parseKdcCode(JsonNode response) {
        if (response == null || response.isNull()) {
            return Optional.empty();
        }
        return findFirstField(response, "class_no")
                .map(JsonNode::asString)
                .map(String::trim)
                .filter(value -> !value.isBlank());
    }

    private static Optional<JsonNode> findFirstField(JsonNode node, String fieldName) {
        if (node.isObject()) {
            JsonNode direct = node.get(fieldName);
            if (direct != null && !direct.isNull()) {
                return Optional.of(direct);
            }
            Iterator<JsonNode> children = node.iterator();
            while (children.hasNext()) {
                Optional<JsonNode> found = findFirstField(children.next(), fieldName);
                if (found.isPresent()) {
                    return found;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                Optional<JsonNode> found = findFirstField(child, fieldName);
                if (found.isPresent()) {
                    return found;
                }
            }
        }
        return Optional.empty();
    }
}
