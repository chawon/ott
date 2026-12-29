package com.watchlog.api.service;

import java.util.List;

final class AnalyticsPlatform {
    private AnalyticsPlatform() {}

    static final List<String> NATIVE = List.of("android_native", "ios_ipados_native", "macos_native", "windows_native");
    static final String CASE = """
            case
                when platform = 'web' then 'web'
                when platform = 'windows_native'
                  or (platform = 'pwa' and properties->>'windowsRuntime' = 'native') then 'windows_native'
                when platform = 'pwa' and nullif(properties->>'windowsRuntime', '') is null
                  and (properties->>'installState' = 'pwa_installed' or client_version = 'web') then 'pwa_web'
                when platform = 'pwa' then 'pwa_unclassified'
                when platform = 'android_native' or (platform = 'twa'
                  and properties->>'androidRuntime' = 'native'
                  and properties->>'installState' = 'twa') then 'android_native'
                when platform = 'twa' and nullif(properties->>'androidRuntime', '') is null
                  and (properties->>'installState' = 'twa'
                    or nullif(properties->>'androidTwaSignal', '') is not null
                    or client_version = 'web') then 'android_twa'
                when platform = 'twa' then 'twa_unclassified'
                when platform = 'macos_native' or (platform = 'ios_native'
                  and lower(properties->>'osFamily') = 'macos') then 'macos_native'
                when platform = 'ios_native' and (lower(properties->>'osFamily') in ('ios', 'ipados')
                    or (nullif(properties->>'osFamily', '') is null
                      and lower(properties->>'deviceType') in ('mobile', 'tablet'))) then 'ios_ipados_native'
                when platform = 'ios_native' then 'apple_unclassified'
            end
            """;

    static final String SESSION_ORDER = """
            order by (resolved_platform in ('pwa_unclassified', 'twa_unclassified', 'apple_unclassified')),
                occurred_at, created_at, event_id
            """;
}
