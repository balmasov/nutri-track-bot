package com.nutritrack.bot.stats;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Aggregate logging metrics from {@code user_day_stats} (no per-user data): active users, week-over-week
 * retention and how many active users log at least two meals a day. "Today" is the UTC date; user days are
 * their local dates, so the windows are approximate by up to a day.
 */
@Service
public class FoodLogMetrics {

    /**
     * @param activeUsers7d              users with entries in the last 7 days
     * @param activeUsers30d             users with entries in the last 30 days
     * @param weeklyRetention            share of the users active in the previous 7 days who are active in the last 7
     * @param twoMealsUserShare7d        share of the 7-day active users averaging ≥ 2 meals per logged day
     * @param twoMealsDayShare7d         share of logged user-days of the last 7 days with ≥ 2 meals
     * @param loggedDays7d               logged user-days in the last 7 days
     */
    public record Snapshot(LocalDate date, long activeUsers7d, long activeUsers30d, Double weeklyRetention,
                           Double twoMealsUserShare7d, Double twoMealsDayShare7d, long loggedDays7d) {

        public Map<String, Object> asMap() {
            java.util.LinkedHashMap<String, Object> map = new java.util.LinkedHashMap<>();
            map.put("date", date.toString());
            map.put("activeUsers7d", activeUsers7d);
            map.put("activeUsers30d", activeUsers30d);
            map.put("weeklyRetention", weeklyRetention);
            map.put("twoMealsUserShare7d", twoMealsUserShare7d);
            map.put("twoMealsDayShare7d", twoMealsDayShare7d);
            map.put("loggedDays7d", loggedDays7d);
            return map;
        }
    }

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public FoodLogMetrics(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public Snapshot snapshot() {
        return snapshot(LocalDate.now(clock.withZone(ZoneOffset.UTC)));
    }

    public Snapshot snapshot(LocalDate today) {
        LocalDate week = today.minusDays(6);
        LocalDate previousWeek = today.minusDays(13);
        LocalDate month = today.minusDays(29);
        return jdbc.queryForObject("""
                        WITH s AS (
                            SELECT user_id, local_date, meals_logged FROM nutri_bot.user_day_stats
                            WHERE local_date BETWEEN ? AND ?
                        ), cur AS (
                            SELECT user_id, avg(meals_logged) AS meals, count(*) AS days,
                                   count(*) FILTER (WHERE meals_logged >= 2) AS two
                            FROM s WHERE local_date >= ? GROUP BY user_id
                        ), prev AS (
                            SELECT DISTINCT user_id FROM s WHERE local_date >= ? AND local_date < ?
                        )
                        SELECT (SELECT count(*) FROM cur) AS active7,
                               (SELECT count(DISTINCT user_id) FROM s) AS active30,
                               (SELECT count(*) FROM prev) AS prev,
                               (SELECT count(*) FROM prev JOIN cur USING (user_id)) AS retained,
                               (SELECT count(*) FROM cur WHERE meals >= 2) AS two_users,
                               (SELECT coalesce(sum(days), 0) FROM cur) AS days,
                               (SELECT coalesce(sum(two), 0) FROM cur) AS two_days""",
                (rs, i) -> {
                    long active7 = rs.getLong("active7");
                    long prev = rs.getLong("prev");
                    long days = rs.getLong("days");
                    return new Snapshot(today, active7, rs.getLong("active30"),
                            share(rs.getLong("retained"), prev), share(rs.getLong("two_users"), active7),
                            share(rs.getLong("two_days"), days), days);
                },
                Date.valueOf(month), Date.valueOf(today), Date.valueOf(week), Date.valueOf(previousWeek),
                Date.valueOf(week));
    }

    private static Double share(long part, long whole) {
        return whole == 0 ? null : Math.round(part * 1000.0 / whole) / 1000.0;
    }
}
