package com.watchlog.api.chatgpt;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.net.URI;
import java.util.Set;

@ConfigurationProperties("public-ai")
public record PublicAiProperties(
        @DefaultValue("https://ottline.app") String origin,
        @DefaultValue("false") boolean allowLoopbackHttpRedirects,
        @DefaultValue("3600") long accessTokenTtlSeconds,
        @DefaultValue("2592000") long refreshTokenTtlSeconds
) {
    public PublicAiProperties {
        var uri = URI.create(origin);
        boolean secure = "https".equals(uri.getScheme());
        boolean local = allowLoopbackHttpRedirects && "http".equals(uri.getScheme())
                && uri.getHost() != null && Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost());
        if ((!secure && !local) || uri.getHost() == null || uri.getRawUserInfo() != null
                || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !Set.of("", "/").contains(uri.getRawPath())) {
            throw new IllegalArgumentException("Invalid public AI origin");
        }
        origin = uri.getScheme() + "://" + uri.getRawAuthority();
        if (accessTokenTtlSeconds <= 0 || refreshTokenTtlSeconds <= 0) {
            throw new IllegalArgumentException("Public AI token TTLs must be positive");
        }
    }

    public String issuer() {
        return origin + "/ai/oauth";
    }

    public String resource() {
        return origin + "/mcp";
    }
}
