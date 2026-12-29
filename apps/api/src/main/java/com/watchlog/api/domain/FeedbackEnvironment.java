package com.watchlog.api.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Embeddable
public record FeedbackEnvironment(
        @Column(name = "client_platform", length = 32) String clientPlatform,
        @Column(name = "app_version", length = 64) String appVersion,
        @Column(name = "os_family", length = 32) String osFamily,
        @Column(name = "locale", length = 16) String locale
) {
    private static final FeedbackEnvironment UNKNOWN = new FeedbackEnvironment(null, null, null, null);
    private static final Set<String> PLATFORMS = Set.of("web", "pwa", "twa", "android", "android_native",
            "ios", "ipados", "ios_native", "ios_ipados_native", "macos", "macos_native", "windows", "windows_native");
    private static final Set<String> SYSTEMS = Set.of("android", "ios", "ipados", "macos", "windows", "linux", "chromeos");
    private static final Pattern VERSION = Pattern.compile("web|[0-9]{1,4}(?:\\.[0-9]{1,4}){1,3}");
    private static final Pattern LOCALE = Pattern.compile("(ko|en)(?:-[a-z]{2})?");

    public static FeedbackEnvironment from(String platform, String version, String os, String language) {
        String safePlatform = normalize(platform);
        String safeVersion = normalize(version);
        String safeOs = normalize(os);
        String safeLanguage = normalize(language);
        return new FeedbackEnvironment(
                PLATFORMS.contains(safePlatform) ? safePlatform : null,
                VERSION.matcher(safeVersion).matches() ? safeVersion : null,
                SYSTEMS.contains(safeOs) ? safeOs : null,
                LOCALE.matcher(safeLanguage).matches() ? safeLanguage : null
        );
    }

    public static FeedbackEnvironment orUnknown(FeedbackEnvironment value) {
        return value == null ? UNKNOWN : value;
    }

    public String label() {
        var components = Stream.of(clientPlatform, appVersion, osFamily, locale)
                .filter(java.util.Objects::nonNull).toList();
        return components.isEmpty() ? "환경 미상" : String.join(" · ", components);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }
}
