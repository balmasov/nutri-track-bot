package com.nutritrack.bot.diary.profile;

import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.List;

/** Reads and changes {@code user_profile}; a profile is created on the first interaction. */
@Service
public class UserProfileService {

    private static final Logger logger = LoggerFactory.getLogger(UserProfileService.class);

    private final JdbcTemplate jdbc;

    public UserProfileService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The user's profile, created with defaults if it does not exist yet. */
    public UserProfile getOrCreate(long userId) {
        List<UserProfile> found = find(userId);
        if (!found.isEmpty()) {
            return found.get(0);
        }
        jdbc.update("INSERT INTO nutri_bot.user_profile (user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING", userId);
        found = find(userId);
        return found.isEmpty() ? UserProfile.defaults(userId) : found.get(0);
    }

    public void setLanguage(long userId, String lang) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET lang = ? WHERE user_id = ?", lang, userId);
    }

    public void setZone(long userId, ZoneId zone) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET tz = ? WHERE user_id = ?", zone.getId(), userId);
    }

    public void setDisplayUnit(long userId, DisplayUnit unit) {
        getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET display_unit = ? WHERE user_id = ?", unit.dbValue(), userId);
    }

    private List<UserProfile> find(long userId) {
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
