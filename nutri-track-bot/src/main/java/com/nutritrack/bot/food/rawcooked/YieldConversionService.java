package com.nutritrack.bot.food.rawcooked;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.Optional;

/**
 * Raw ↔ cooked conversion of a single food with the user's own factor when there is one (prompt 07). Factors
 * belong to the uncooked (raw/dry) food: measured yields of single-ingredient recipes are recorded for it, and
 * manual factors are stored for it. Priority: {@link YieldFactors}. Energy and macros are those of the raw
 * amount (dry matter is kept while cooking, only water changes), so a cooked entry logged by raw weight is as
 * exact as the user's factor.
 */
@Service
public class YieldConversionService {

    private final RawCookedService rawCooked;
    private final UserYieldRepository yields;
    private final FoodRepository foods;
    private final Clock clock;

    public YieldConversionService(RawCookedService rawCooked, UserYieldRepository yields, FoodRepository foods,
                                  Clock clock) {
        this.rawCooked = rawCooked;
        this.yields = yields;
        this.foods = foods;
        this.clock = clock;
    }

    /**
     * What a food converts between: its uncooked food and, when the reference data has one, its cooked variant.
     * A food without a raw/cooked pair can still be converted with the user's own factor (not a cooked food).
     */
    public record Target(FoodItem raw, FoodItem cooked) {

        public long rawFoodId() {
            return raw.id();
        }
    }

    /**
     * @param fromState RAW/DRY or COOKED: what the user gave
     * @param total     energy and macros of the amount (from the raw food's values)
     */
    public record Conversion(Target target, YieldFactor factor, double rawGrams, double cookedGrams,
                             PrepState fromState, Nutrients total) {

        public boolean fromCooked() {
            return fromState == PrepState.COOKED;
        }
    }

    /** The conversion target of a food; empty for a cooked food without a raw counterpart. */
    public Optional<Target> target(long foodId) {
        Optional<FoodItem> food = foods.findById(foodId);
        if (food.isEmpty()) {
            return Optional.empty();
        }
        Optional<RawCookedService.Variants> variants = rawCooked.variants(foodId);
        if (variants.isPresent()) {
            Optional<FoodItem> raw = foods.findById(variants.get().rawFoodId());
            Optional<FoodItem> cooked = foods.findById(variants.get().cookedFoodId());
            if (raw.isPresent() && cooked.isPresent()) {
                return Optional.of(new Target(raw.get(), cooked.get()));
            }
        }
        return food.get().state() == PrepState.COOKED ? Optional.empty() : Optional.of(new Target(food.get(), null));
    }

    /** The factor to use for the user and the target, by priority; empty: ask the user to weigh once. */
    public Optional<YieldFactor> factor(long userId, Target target) {
        long rawId = target.rawFoodId();
        YieldFactors.Reference reference = target.cooked() == null ? null
                : yields.reference(rawId, target.cooked().id()).orElse(null);
        return YieldFactors.choose(yields.measured(userId, rawId), yields.manual(userId, rawId).orElse(null), reference);
    }

    /** Converts {@code grams} given in {@code fromState} (raw/dry or cooked); empty when no factor is known. */
    public Optional<Conversion> convert(long userId, Target target, double grams, PrepState fromState) {
        return factor(userId, target).map(factor -> convert(target, factor, grams, fromState));
    }

    /** Pure arithmetic of {@link #convert(long, Target, double, PrepState)}. */
    public static Conversion convert(Target target, YieldFactor factor, double grams, PrepState fromState) {
        boolean fromCooked = fromState == PrepState.COOKED;
        double rawGrams = fromCooked ? YieldMath.rawGrams(grams, factor.factor()) : grams;
        double cookedGrams = fromCooked ? grams : YieldMath.cookedGrams(grams, factor.factor());
        Nutrients total = target.raw().per100().forGrams(rawGrams);
        return new Conversion(target, factor, rawGrams, cookedGrams, fromCooked ? PrepState.COOKED : PrepState.RAW,
                total);
    }

    public Optional<String> foodName(long foodId) {
        return foods.findById(foodId).map(FoodItem::name);
    }

    /** Stores the user's own factor ("my rice ×2.8") for the target's uncooked food. */
    public void saveManual(long userId, Target target, double factor) {
        if (!YieldFactors.plausible(factor)) {
            throw new IllegalArgumentException("Implausible yield factor " + factor);
        }
        yields.saveManual(userId, target.rawFoodId(), factor, clock.instant());
    }
}
