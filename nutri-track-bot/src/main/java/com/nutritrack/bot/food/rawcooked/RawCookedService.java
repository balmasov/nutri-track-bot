package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Converts an amount of a food between its uncooked (raw/dry) and cooked state using the reference
 * yield of {@code raw_cooked_pair}. Used by prompts 04 (recipes) and 07 (yields).
 */
@Service
public class RawCookedService {

    /** Generic methods first when a food has several cooked variants. */
    private static final List<String> METHOD_PREFERENCE = List.of("cooked", "boiled", "simmered", "steamed",
            "roasted", "baked", "braised", "stewed", "broiled", "grilled", "poached", "microwaved");

    private final JdbcTemplate jdbc;
    private final FoodRepository foods;

    public RawCookedService(JdbcTemplate jdbc, FoodRepository foods) {
        this.jdbc = jdbc;
        this.foods = foods;
    }

    record PairRow(long id, long rawFoodId, long cookedFoodId, String method, double yieldFactor, String source) {
    }

    /**
     * @param foodId    a food of a raw/cooked pair (either side)
     * @param grams     amount in {@code fromState}
     * @param fromState RAW/DRY or COOKED
     * @param toState   RAW/DRY or COOKED
     * @return empty when the food has no pair with a known yield
     */
    public Optional<ConversionResult> convert(long foodId, double grams, PrepState fromState, PrepState toState) {
        return convert(foodId, grams, fromState, toState, null);
    }

    public Optional<ConversionResult> convert(long foodId, double grams, PrepState fromState, PrepState toState,
                                              String method) {
        requireConvertible(fromState);
        requireConvertible(toState);
        Optional<PairRow> pair = findPair(foodId, method);
        if (pair.isEmpty()) {
            return Optional.empty();
        }
        PairRow p = pair.get();
        boolean foodIsRaw = p.rawFoodId() == foodId;
        FoodItem food = foods.findById(foodId).orElseThrow();
        return Optional.of(compute(food.per100(), foodIsRaw, grams, fromState, toState, p.yieldFactor(), p.id(),
                p.source(), p.rawFoodId(), p.cookedFoodId()));
    }

    /**
     * Pure arithmetic: {@code per100} are the values of the food given by id, which is the raw side
     * if {@code foodIsRaw}.
     */
    static ConversionResult compute(Nutrients per100, boolean foodIsRaw, double grams, PrepState fromState,
                                    PrepState toState, double yield, long pairId, String source,
                                    long rawFoodId, long cookedFoodId) {
        boolean fromCooked = fromState == PrepState.COOKED;
        boolean toCooked = toState == PrepState.COOKED;
        double rawGrams = fromCooked ? YieldMath.rawGrams(grams, yield) : grams;
        double cookedGrams = fromCooked ? grams : YieldMath.cookedGrams(grams, yield);
        Nutrients rawPer100 = foodIsRaw ? per100 : YieldMath.rawPer100(per100, yield);
        Nutrients cookedPer100 = foodIsRaw ? YieldMath.cookedPer100(per100, yield) : per100;
        Nutrients total = foodIsRaw ? rawPer100.forGrams(rawGrams) : cookedPer100.forGrams(cookedGrams);
        return new ConversionResult(grams, fromState, toCooked ? cookedGrams : rawGrams, toState, total,
                toCooked ? cookedPer100 : rawPer100, yield, pairId, source, rawFoodId, cookedFoodId);
    }

    private Optional<PairRow> findPair(long foodId, String method) {
        List<PairRow> pairs = jdbc.query("""
                        SELECT id, raw_food_id, cooked_food_id, method, yield_factor, source
                        FROM nutri_bot.raw_cooked_pair
                        WHERE (raw_food_id = ? OR cooked_food_id = ?) AND yield_factor IS NOT NULL
                        ORDER BY id""",
                (rs, i) -> new PairRow(rs.getLong("id"), rs.getLong("raw_food_id"), rs.getLong("cooked_food_id"),
                        rs.getString("method"), rs.getDouble("yield_factor"), rs.getString("source")),
                foodId, foodId);
        return pairs.stream()
                .filter(p -> method == null || method.equalsIgnoreCase(p.method()))
                .min(java.util.Comparator.comparingInt(p -> {
                    int index = METHOD_PREFERENCE.indexOf(p.method() == null ? "cooked" : p.method());
                    return index < 0 ? METHOD_PREFERENCE.size() : index;
                }));
    }

    private static void requireConvertible(PrepState state) {
        if (state != PrepState.COOKED && !state.uncooked()) {
            throw new IllegalArgumentException("Only raw/dry ↔ cooked conversions are supported, got " + state);
        }
    }
}
