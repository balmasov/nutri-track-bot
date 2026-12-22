package com.nutritrack.bot.appapi;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.regex.Pattern;

/**
 * {@code app-api.status.*}: which app versions this server supports, set by the operator without a release of the
 * server ({@code docs/deploy/RUNBOOK.md}, "App versions"). A mistake here can lock every user out of the online
 * features, so impossible values stop the start instead of being served.
 *
 * @param minSupportedVersionCode oldest {@code versionCode} the server still talks to (APP_MIN_SUPPORTED_VERSION_CODE);
 *                                older apps stop their food and relay calls and ask for an update
 * @param latestVersionCode       newest {@code versionCode} in the store (APP_LATEST_VERSION_CODE)
 * @param noticeKey               key of a text the app knows, e.g. {@code maintenance} (APP_NOTICE_KEY); empty: none
 */
@ConfigurationProperties("app-api.status")
public record AppStatusProperties(Integer minSupportedVersionCode, Integer latestVersionCode, String noticeKey) {

    /** The app looks the key up in its own texts; anything else would be a text without a translation. */
    static final Pattern NOTICE_KEY = Pattern.compile("[a-z0-9_]{1,40}");

    public AppStatusProperties {
        minSupportedVersionCode = minSupportedVersionCode == null ? 1 : minSupportedVersionCode;
        latestVersionCode = latestVersionCode == null ? Math.max(1, minSupportedVersionCode) : latestVersionCode;
        noticeKey = noticeKey == null || noticeKey.isBlank() ? null : noticeKey.strip();
        if (minSupportedVersionCode < 1) {
            throw new IllegalArgumentException(
                    "APP_MIN_SUPPORTED_VERSION_CODE must be at least 1, not " + minSupportedVersionCode);
        }
        if (latestVersionCode < minSupportedVersionCode) {
            // Every app would be told to update, and there is no version that would be new enough.
            throw new IllegalArgumentException("APP_LATEST_VERSION_CODE (" + latestVersionCode
                    + ") must not be below APP_MIN_SUPPORTED_VERSION_CODE (" + minSupportedVersionCode + ")");
        }
        if (noticeKey != null && !NOTICE_KEY.matcher(noticeKey).matches()) {
            throw new IllegalArgumentException(
                    "APP_NOTICE_KEY must be a key of 1 to 40 characters from a-z, 0-9 and _, not a text");
        }
    }
}
