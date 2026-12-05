package com.nutritrack.bot.food.product;

import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;

/**
 * A loggable product or food, whatever table it lives in. {@link #per100()} is per 100 g (per 100 ml
 * when {@link #basisUnit()} is {@code ml}); {@link #serving()} holds the label serving with its stored
 * per-serving values (null when unknown); {@link #packageSize()} is in the basis unit (null when unknown).
 */
public record Product(ProductRef ref,
                      String name,
                      String brand,
                      FoodSource source,
                      int confidence,
                      PrepState state,
                      String basisUnit,
                      Nutrients per100,
                      LabelServing serving,
                      Double packageSize) {

    /**
     * Label serving: {@code size} in {@code unit} (g or ml), the label's own description ("1/4 cup (40g)")
     * and the values per serving as stored (FDC Branded: reconstructed label values; user products: as
     * typed from the label; Open Food Facts: per 100 g × serving quantity).
     */
    public record LabelServing(double size, String unit, String description, Nutrients perServing) {
    }

    public boolean openFoodFacts() {
        return ref instanceof ProductRef.Off;
    }

    public Long foodId() {
        return ref instanceof ProductRef.Food food ? food.foodId() : null;
    }

    public String offCode() {
        return ref instanceof ProductRef.Off off ? off.code() : null;
    }

    /** Name as stored in the diary: brand + name unless the name already contains the brand. */
    public String diaryName() {
        if (brand == null || name.toLowerCase(java.util.Locale.ROOT).contains(brand.toLowerCase(java.util.Locale.ROOT))) {
            return name;
        }
        return brand + " " + name;
    }

    public Nutrients forGrams(double grams) {
        return per100.forGrams(grams);
    }

    /** Values of {@code servings} label servings (the stored per-serving values, not per 100 g × weight). */
    public Nutrients forServings(double servings) {
        if (serving == null) {
            throw new IllegalStateException("No label serving for " + ref.encode());
        }
        return serving.perServing().scale(servings);
    }

    public boolean hasPackage() {
        return packageSize != null && packageSize > 0;
    }
}
