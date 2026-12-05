package com.nutritrack.bot.diary.profile;

import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Reads and changes {@code user_profile}; a profile is created on the first interaction. */
@Service
public class UserProfileService {

    private static final Logger logger = LoggerFactory.getLogger(UserProfileService.class);

    /** Published after a user's time zone changed (reminders move with it). */
    public record ZoneChanged(long userId, ZoneId zone) {
    }

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;

    public UserProfileService(JdbcTemplate jdbc, ApplicationEventPublisher events) {
        this.jdbc = jdbc;
        this.events = events;
    }

    /** The user's profile, created with defaults if it does not exist yet. */
    public UserProfile getOrCreate(long userId) {
        List<UserProfile> found = rows(userId);
        if (!found.isEmpty()) {
            return found.get(0);
        }
        jdbc.update("INSERT INTO nutri_bot.user_profile (user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING", userId);
        found = rows(userId);
        return found.isEmpty() ? UserProfile.defaults(userId) : found.get(0);
    }

    /** The user's profile if one exists (nothing is created; e.g. for inline queries from non-users). */
    public Optional<UserProfile> find(long userId) {
        return rows(userId).stream().findFirst();
    }

    public void setLanguage(long userId, String lang) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET lang = ? WHERE user_id = ?", lang, userId);
    }

    public void setZone(long userId, ZoneId zone) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET tz = ? WHERE user_id = ?", zone.getId(), userId);
        events.publishEvent(new ZoneChanged(userId, zone));
    }

    /** Remembers the Telegram client language of the user's latest update (for bot-initiated messages). */
    public void rememberTelegramLanguage(long userId, Locale telegramLocale) {
        if (telegramLocale == null || telegramLocale.getLanguage().isEmpty()) {
            return;
        }
        String language = telegramLocale.getLanguage();
        jdbc.update("""
                UPDATE nutri_bot.user_profile SET telegram_lang = ?
                WHERE user_id = ? AND telegram_lang IS DISTINCT FROM ?""", language, userId, language);
    }

    /** The language for a message without an update (reminders): the override, else the last Telegram language. */
    public Locale locale(long userId) {
        UserProfile profile = getOrCreate(userId);
        List<String> telegram = jdbc.queryForList("SELECT telegram_lang FROM nutri_bot.user_profile WHERE user_id = ?",
                String.class, userId);
        String language = telegram.isEmpty() ? null : telegram.get(0);
        return profile.locale(language == null ? null : Locale.forLanguageTag(language));
    }

    public void setDisplayUnit(long userId, DisplayUnit unit) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET display_unit = ? WHERE user_id = ?", unit.dbValue(), userId);
    }

    private List<UserProfile> rows(long userId) {
        return jdbc.query("SELECT user_id, lang, tz, display_unit, tracking_mode FROM nutri_bot.user_profile WHERE user_id = ?",
                (rs, i) -> new UserProfile(rs.getLong("user_id"), rs.getString("lang"), zone(rs.getString("tz")),
                        DisplayUnit.fromDb(rs.getString("display_unit")), rs.getString("tracking_mode")),
                userId);
    }

    private static ZoneId zone(String id) {
        try {
            return ZoneId.of(id);
        } catch (DateTimeException e) {
            logger.warn("Unknown time zone {} in user_profile, using {}", id, UserProfile.DEFAULT_ZONE);
            return UserProfile.DEFAULT_ZONE;
        }
    }
}
