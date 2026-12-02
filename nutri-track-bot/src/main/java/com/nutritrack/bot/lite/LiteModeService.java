package com.nutritrack.bot.lite;

import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;

/**
 * Tracking mode ({@code user_profile.tracking_mode}: full or lite) and the one-time lite-mode offer. The offer is
 * claimed atomically ({@code lite_offered_at} goes from NULL to now), so it is shown at most once even when a
 * reminder and the user's own /today race; switching the mode in /settings also counts as offered.
 */
@Service
public class LiteModeService {

    private final JdbcTemplate jdbc;
    private final UserProfileService profiles;
    private final LiteProperties properties;
    private final LiteOfferRule rule;
    private final Clock clock;

    public LiteModeService(JdbcTemplate jdbc, UserProfileService profiles, LiteProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.properties = properties;
        this.rule = properties.offerRule();
        this.clock = clock;
    }

    public LiteProperties properties() {
        return properties;
    }

    /** Switches the tracking mode (from /settings or the offer). */
    public void setLite(long userId, boolean lite) {
        profiles.getOrCreate(userId);
        jdbc.update("""
                        UPDATE nutri_bot.user_profile SET tracking_mode = ?, lite_offered_at = coalesce(lite_offered_at, now())
                        WHERE user_id = ?""",
                lite ? UserProfile.LITE : UserProfile.FULL, userId);
    }

    /** "Try lite mode" on the offer. */
    public void accept(long userId) {
        setLite(userId, true);
        answer(userId, "accepted");
    }

    /** "No thanks" on the offer: never offered again. */
    public void dismiss(long userId) {
        profiles.getOrCreate(userId);
        jdbc.update("UPDATE nutri_bot.user_profile SET lite_offered_at = coalesce(lite_offered_at, now()) WHERE user_id = ?",
                userId);
        answer(userId, "dismissed");
    }

    private void answer(long userId, String answer) {
        jdbc.update("UPDATE nutri_bot.user_profile SET lite_offer_answer = ? WHERE user_id = ?", answer, userId);
    }

    /** Whether the offer is due now (no side effects). */
    public boolean offerDue(long userId) {
        UserProfile profile = profiles.getOrCreate(userId);
        Map<String, Object> row = jdbc.queryForMap("SELECT lite_offered_at FROM nutri_bot.user_profile WHERE user_id = ?",
                userId);
        boolean offered = row.get("lite_offered_at") != null;
        if (profile.lite() || offered) {
            return false;
        }
        LocalDate today = profile.today(clock);
        LocalDate first = jdbc.queryForObject("SELECT min(local_date) FROM nutri_bot.user_day_stats WHERE user_id = ?",
                LocalDate.class, userId);
        Integer logged = jdbc.queryForObject("""
                        SELECT count(*) FROM nutri_bot.user_day_stats
                        WHERE user_id = ? AND local_date >= ? AND local_date < ?""",
                Integer.class, userId, Date.valueOf(rule.windowStart(today)), Date.valueOf(today));
        return rule.due(today, first, logged == null ? 0 : logged, false, false);
    }

    /**
     * If the offer is due, marks it as shown and returns true: the caller must show it now. At most one caller
     * ever gets true for a user.
     */
    public boolean claimOffer(long userId) {
        if (!offerDue(userId)) {
            return false;
        }
        return jdbc.update("""
                UPDATE nutri_bot.user_profile SET lite_offered_at = now()
                WHERE user_id = ? AND lite_offered_at IS NULL AND tracking_mode = 'full'""", userId) == 1;
    }
}
