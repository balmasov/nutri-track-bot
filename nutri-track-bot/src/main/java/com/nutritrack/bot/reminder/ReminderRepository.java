package com.nutritrack.bot.reminder;

import com.nutritrack.bot.diary.model.Meal;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

/** SQL of {@code reminder_settings} and {@code bot_message_log}. */
@Repository
public class ReminderRepository {

    private static final String COLUMNS = """
            user_id, enabled, breakfast_time, lunch_time, dinner_time, summary_time, weekend_nudges, weekly_enabled,
            weekly_day, weekly_time, input_target, blocked_at""";

    private static final RowMapper<ReminderSettings> MAPPER = ReminderRepository::map;

    private final JdbcTemplate jdbc;

    public ReminderRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ReminderSettings> find(long userId) {
        return jdbc.query("SELECT " + COLUMNS + " FROM nutri_bot.reminder_settings WHERE user_id = ?", MAPPER, userId)
                .stream().findFirst();
    }

    /** The settings; defaults (everything off) for a user who never opened /reminders. */
    public ReminderSettings get(long userId) {
        return find(userId).orElseGet(() -> ReminderSettings.defaults(userId));
    }

    private void ensure(long userId) {
        jdbc.update("INSERT INTO nutri_bot.reminder_settings (user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING",
                userId);
    }

    /** Master switch of meal reminders and the evening summary; switching on clears a 403 block. */
    public void setEnabled(long userId, boolean enabled) {
        ensure(userId);
        jdbc.update("""
                UPDATE nutri_bot.reminder_settings SET enabled = ?, blocked_at = CASE WHEN ? THEN NULL ELSE blocked_at END,
                    updated_at = now() WHERE user_id = ?""", enabled, enabled, userId);
    }

    /** Sets the time of a meal reminder or the summary (null = off) or of the weekly report. */
    public void setTime(long userId, ReminderKind kind, LocalTime time) {
        ensure(userId);
        String column = switch (kind) {
            case BREAKFAST -> "breakfast_time";
            case LUNCH -> "lunch_time";
            case DINNER -> "dinner_time";
            case SUMMARY -> "summary_time";
            case WEEKLY -> "weekly_time";
        };
        if (kind == ReminderKind.WEEKLY && time == null) {
            setWeekly(userId, false);
            return;
        }
        jdbc.update("UPDATE nutri_bot.reminder_settings SET " + column + " = ?, updated_at = now() WHERE user_id = ?",
                time == null ? null : Time.valueOf(time), userId);
        if (kind == ReminderKind.WEEKLY) {
            setWeekly(userId, true);
        }
    }

    public void setWeekly(long userId, boolean enabled) {
        ensure(userId);
        jdbc.update("""
                UPDATE nutri_bot.reminder_settings SET weekly_enabled = ?,
                    blocked_at = CASE WHEN ? THEN NULL ELSE blocked_at END, updated_at = now() WHERE user_id = ?""",
                enabled, enabled, userId);
    }

    public void setWeeklyDay(long userId, DayOfWeek day) {
        ensure(userId);
        jdbc.update("UPDATE nutri_bot.reminder_settings SET weekly_day = ?, weekly_enabled = true, blocked_at = NULL,"
                + " updated_at = now() WHERE user_id = ?", day.getValue(), userId);
    }

    public void setWeekendNudges(long userId, boolean on) {
        ensure(userId);
        jdbc.update("UPDATE nutri_bot.reminder_settings SET weekend_nudges = ?, updated_at = now() WHERE user_id = ?",
                on, userId);
    }

    public void setInputTarget(long userId, ReminderKind kind) {
        ensure(userId);
        jdbc.update("UPDATE nutri_bot.reminder_settings SET input_target = ? WHERE user_id = ?",
                kind == null ? null : String.valueOf(kind.code()), userId);
    }

    /** Telegram 403: switches everything off and remembers when. */
    public void markBlocked(long userId) {
        ensure(userId);
        jdbc.update("""
                UPDATE nutri_bot.reminder_settings SET enabled = false, weekly_enabled = false, blocked_at = now(),
                    updated_at = now() WHERE user_id = ?""", userId);
    }

    // --- bot-initiated messages ----------------------------------------------------------------------

    public int sentCount(long userId, LocalDate date) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.bot_message_log WHERE user_id = ? AND local_date = ?",
                Integer.class, userId, Date.valueOf(date));
        return n == null ? 0 : n;
    }

    public boolean sent(long userId, LocalDate date, String kind) {
        Integer n = jdbc.queryForObject("""
                        SELECT count(*) FROM nutri_bot.bot_message_log WHERE user_id = ? AND local_date = ? AND kind = ?""",
                Integer.class, userId, Date.valueOf(date), kind);
        return n != null && n > 0;
    }

    /** Records a bot-initiated message; false if this (non-snooze) kind was already recorded for the day. */
    public boolean recordSent(long userId, LocalDate date, String kind) {
        try {
            jdbc.update("INSERT INTO nutri_bot.bot_message_log (user_id, local_date, kind) VALUES (?, ?, ?)",
                    userId, Date.valueOf(date), kind);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    public void deleteSent(long userId, LocalDate date, String kind) {
        jdbc.update("""
                DELETE FROM nutri_bot.bot_message_log WHERE id = (SELECT max(id) FROM nutri_bot.bot_message_log
                    WHERE user_id = ? AND local_date = ? AND kind = ?)""", userId, Date.valueOf(date), kind);
    }

    // --- diary facts ---------------------------------------------------------------------------------

    public boolean mealLogged(long userId, LocalDate date, Meal meal) {
        Integer n = jdbc.queryForObject("""
                        SELECT count(*) FROM nutri_bot.diary_entry
                        WHERE user_id = ? AND local_date = ? AND meal = ? AND deleted_at IS NULL""",
                Integer.class, userId, Date.valueOf(date), meal.dbValue());
        return n != null && n > 0;
    }

    /** Days in [from, to] with entries (from {@code user_day_stats}). */
    public int daysLogged(long userId, LocalDate from, LocalDate to) {
        Integer n = jdbc.queryForObject("""
                        SELECT count(*) FROM nutri_bot.user_day_stats WHERE user_id = ? AND local_date BETWEEN ? AND ?""",
                Integer.class, userId, Date.valueOf(from), Date.valueOf(to));
        return n == null ? 0 : n;
    }

    private static ReminderSettings map(ResultSet rs, int row) throws SQLException {
        Timestamp blocked = rs.getTimestamp("blocked_at");
        String target = rs.getString("input_target");
        return new ReminderSettings(rs.getLong("user_id"), rs.getBoolean("enabled"), time(rs, "breakfast_time"),
                time(rs, "lunch_time"), time(rs, "dinner_time"), time(rs, "summary_time"),
                rs.getBoolean("weekend_nudges"), rs.getBoolean("weekly_enabled"),
                DayOfWeek.of(rs.getInt("weekly_day")), time(rs, "weekly_time"),
                ReminderKind.fromCode(target).orElse(null), blocked == null ? null : blocked.toInstant());
    }

    private static LocalTime time(ResultSet rs, String column) throws SQLException {
        Time time = rs.getTime(column);
        return time == null ? null : time.toLocalTime();
    }
}
