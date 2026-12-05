package com.nutritrack.bot.food.rawcooked;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The user's factors in {@code user_yield} (measured: from single-ingredient recipes, written by
 * {@code RecipeRepository}; manual: typed by the user), the reference yield of a raw/cooked pair, and the
 * "Set my factor" / "Weigh it once" dialog context ({@code yield_pending}).
 */
@Repository
public class UserYieldRepository {

    private final JdbcTemplate jdbc;

    public UserYieldRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The latest {@link YieldFactors#MEASURED_COUNT} measured factors of a food, latest first. */
    public List<YieldFactors.Stored> measured(long userId, long foodId) {
        return jdbc.query("""
                        SELECT factor, measured_at FROM nutri_bot.user_yield
                        WHERE user_id = ? AND food_id = ? AND source = 'measured'
                        ORDER BY measured_at DESC, id DESC LIMIT ?""",
                (rs, i) -> new YieldFactors.Stored(rs.getDouble("factor"), rs.getTimestamp("measured_at").toInstant()),
                userId, foodId, YieldFactors.MEASURED_COUNT);
    }

    /** The latest manual factor of a food. */
    public Optional<YieldFactors.Stored> manual(long userId, long foodId) {
        return jdbc.query("""
                        SELECT factor, measured_at FROM nutri_bot.user_yield
                        WHERE user_id = ? AND food_id = ? AND source = 'manual'
                        ORDER BY measured_at DESC, id DESC LIMIT 1""",
                (rs, i) -> new YieldFactors.Stored(rs.getDouble("factor"), rs.getTimestamp("measured_at").toInstant()),
                userId, foodId).stream().findFirst();
    }

    /** Whether the user has any factor (measured or manual) for the food. */
    public boolean hasAny(long userId, long foodId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM nutri_bot.user_yield WHERE user_id = ? AND food_id = ?",
                Integer.class, userId, foodId);
        return n != null && n > 0;
    }

    public void saveManual(long userId, long foodId, double factor, Instant at) {
        jdbc.update("""
                        INSERT INTO nutri_bot.user_yield (user_id, food_id, factor, source, measured_at)
                        VALUES (?, ?, ?, 'manual', ?)""",
                userId, foodId, factor, Timestamp.from(at));
    }

    /** Reference yield of the pair {@code rawFoodId} → {@code cookedFoodId}. */
    public Optional<YieldFactors.Reference> reference(long rawFoodId, long cookedFoodId) {
        return jdbc.query("""
                        SELECT yield_factor, source FROM nutri_bot.raw_cooked_pair
                        WHERE raw_food_id = ? AND cooked_food_id = ? AND yield_factor IS NOT NULL""",
                (rs, i) -> new YieldFactors.Reference(rs.getDouble("yield_factor"), rs.getString("source")),
                rawFoodId, cookedFoodId).stream().findFirst();
    }

    public void setPending(long userId, long foodId) {
        jdbc.update("""
                INSERT INTO nutri_bot.yield_pending (user_id, food_id) VALUES (?, ?)
                ON CONFLICT (user_id) DO UPDATE SET food_id = EXCLUDED.food_id, updated_at = now()""", userId, foodId);
    }

    public Optional<Long> pending(long userId) {
        return jdbc.queryForList("SELECT food_id FROM nutri_bot.yield_pending WHERE user_id = ?", Long.class, userId)
                .stream().findFirst();
    }

    public void clearPending(long userId) {
        jdbc.update("DELETE FROM nutri_bot.yield_pending WHERE user_id = ?", userId);
    }
}
