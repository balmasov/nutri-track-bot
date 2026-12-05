package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import org.springframework.stereotype.Component;

import java.util.Locale;

/** The profile and language of a Mini App user (read only; the profile is created by {@code GET /me}). */
@Component
public class MiniAppSession {

    private final UserProfileService profiles;

    public MiniAppSession(UserProfileService profiles) {
        this.profiles = profiles;
    }

    public UserProfile profile(InitDataValidator.WebAppUser user) {
        return profiles.find(user.id()).orElseGet(() -> UserProfile.defaults(user.id()));
    }

    /** The profile's language override, else Russian for a Russian Telegram client, else English. */
    public static Locale locale(UserProfile profile, InitDataValidator.WebAppUser user) {
        return profile.locale(user.languageCode() == null ? null : Locale.forLanguageTag(user.languageCode()));
    }

    public Locale locale(InitDataValidator.WebAppUser user) {
        return locale(profile(user), user);
    }
}
