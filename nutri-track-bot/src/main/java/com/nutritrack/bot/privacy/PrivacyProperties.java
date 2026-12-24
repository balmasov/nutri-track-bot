package com.nutritrack.bot.privacy;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.LocalDate;

/**
 * {@code privacy.*}: what only the owner can fill in on the privacy policy page.
 *
 * @param contactEmail  where people can ask about privacy (PRIVACY_CONTACT_EMAIL)
 * @param effectiveDate the day the reviewed policy takes effect (PRIVACY_POLICY_DATE)
 */
@ConfigurationProperties("privacy")
public record PrivacyProperties(String contactEmail, LocalDate effectiveDate) {

    public PrivacyProperties {
        contactEmail = contactEmail == null ? "" : contactEmail.strip();
    }

    /** Not reviewed yet: the page says so. */
    public boolean draft() {
        return contactEmail.isEmpty() || effectiveDate == null;
    }
}
