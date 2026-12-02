package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.rawcooked.YieldMath;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds {@code raw_cooked_pair} from SR Legacy / FNDDS / Foundation foods: within one source, foods
 * with the same {@link FoodStateParser#baseKey base key} pair their raw/dry variant with each cooked
 * variant ("Rice, white, long-grain, regular, raw, enriched" ↔ "…, enriched, cooked").
 * <p>
 * The reference yield comes from the water balance ({@link YieldMath#yieldFromWater}); it is left
 * NULL for frying and battered/breaded foods, where added fat or coating breaks the assumption.
 * TODO: import the USDA Table of Cooking Yields for Meat and Poultry once it is available as data
 * (it is only published as a PDF; see docs/data/fdc-mapping.md).
 */
@Component
public class RawCookedPairBuilder {

    static final String SOURCE_SUFFIX = ":water_balance";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public RawCookedPairBuilder(JdbcTemplate jdbc, TransactionTemplate transactions) {
        this.jdbc = jdbc;
        this.transactions = transactions;
    }

    record Candidate(long id, String source, String name, PrepState state, String method, Double water) {
    }

    record Pair(long rawId, long cookedId, String method, Double yield, String source) {
    }

    /** Replaces all FDC-derived pairs. @return number of pairs */
    public int rebuild() {
        List<Candidate> candidates = jdbc.query("""
                        SELECT id, source, name_en, state, cooking_method, water_100g
                        FROM nutri_bot.food
                        WHERE is_generic AND active AND state IN ('raw', 'dry', 'cooked')""",
                (rs, i) -> new Candidate(rs.getLong("id"), rs.getString("source"), rs.getString("name_en"),
                        PrepState.fromDb(rs.getString("state")), rs.getString("cooking_method"),
                        rs.getObject("water_100g") == null ? null : rs.getDouble("water_100g")));
        List<Pair> pairs = pairs(candidates);
        transactions.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM nutri_bot.raw_cooked_pair WHERE source LIKE 'fdc_%'");
            jdbc.batchUpdate("""
                            INSERT INTO nutri_bot.raw_cooked_pair (raw_food_id, cooked_food_id, method, yield_factor, source)
                            VALUES (?, ?, ?, ?, ?) ON CONFLICT (raw_food_id, cooked_food_id) DO NOTHING""",
                    pairs, 1000, (ps, p) -> {
                        ps.setLong(1, p.rawId());
                        ps.setLong(2, p.cookedId());
                        ps.setString(3, p.method());
                        ps.setObject(4, p.yield());
                        ps.setString(5, p.source());
                    });
        });
        return pairs.size();
    }

    static List<Pair> pairs(List<Candidate> candidates) {
        Map<String, List<Candidate>> groups = new HashMap<>();
        for (Candidate candidate : candidates) {
            String key = candidate.source() + "#" + FoodStateParser.baseKey(candidate.name());
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(candidate);
        }
        List<Pair> pairs = new ArrayList<>();
        for (List<Candidate> group : groups.values()) {
            for (Candidate raw : group) {
                if (!raw.state().uncooked()) {
                    continue;
                }
                for (Candidate cooked : group) {
                    if (cooked.state() != PrepState.COOKED) {
                        continue;
                    }
                    Double yield = addsFatOrCoating(cooked) ? null : YieldMath.yieldFromWater(raw.water(), cooked.water());
                    pairs.add(new Pair(raw.id(), cooked.id(), cooked.method(), yield,
                            raw.source() + (yield == null ? "" : SOURCE_SUFFIX)));
                }
            }
        }
        return pairs;
    }

    private static boolean addsFatOrCoating(Candidate cooked) {
        String name = cooked.name().toLowerCase();
        return (cooked.method() != null && cooked.method().contains("fried"))
                || name.contains("batter") || name.contains("breaded") || name.contains("flour");
    }
}
