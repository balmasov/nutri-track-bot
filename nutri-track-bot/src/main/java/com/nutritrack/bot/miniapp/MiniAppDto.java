package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Totals;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.recipe.model.Cookware;
import com.nutritrack.bot.recipe.model.RecipeIngredient;
import com.nutritrack.bot.recipe.model.RecipeVersion;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * JSON shapes of the Mini App API. Amounts are always grams (the SPA converts for display with
 * {@link Me#gramsPerOunce()}); nutrient values are null when unknown, never 0.
 */
public final class MiniAppDto {

    private MiniAppDto() {
    }

    public record NutrientValues(Double kcal, Double protein, Double fat, Double carbs) {
        static NutrientValues of(Nutrients n) {
            return n == null ? null : new NutrientValues(n.kcal(), n.protein(), n.fat(), n.carbs());
        }
    }

    public record Zone(String id, String label) {
    }

    /** The user, their settings, today's date in their zone and the UI texts in their language. */
    public record Me(long userId, String firstName, String lang, String langOverride, String timeZone, String unit,
                     String trackingMode, LocalDate today, double gramsPerOunce, List<Zone> zones,
                     Map<String, String> texts) {
    }

    // --- diary ---------------------------------------------------------------------------------------

    public record DayTotal(LocalDate date, int entries, Double kcal, Double protein, Double fat, Double carbs,
                           boolean incomplete) {
        static DayTotal of(DiaryRepository.DayTotal t) {
            return new DayTotal(t.date(), t.entries(), t.kcal(), t.protein(), t.fat(), t.carbs(), t.incomplete());
        }
    }

    public record Month(String month, LocalDate today, List<DayTotal> days) {
    }

    public record Entry(long id, String meal, String description, Double grams, Double servings, Double kcal,
                        Double protein, Double fat, Double carbs, String source, boolean quickAdd) {
        static Entry of(DiaryEntry e, String description) {
            return new Entry(e.id(), e.meal().dbValue(), description, e.grams(),
                    e.servings(), e.kcal(), e.protein(), e.fat(), e.carbs(), e.source(), e.quickAdd());
        }
    }

    public record DayTotals(Double kcal, Double protein, Double fat, Double carbs, boolean incomplete) {
        static DayTotals of(Totals t) {
            return new DayTotals(t.kcal(), t.protein(), t.fat(), t.carbs(), t.incomplete());
        }
    }

    public record Day(LocalDate date, DayTotals totals, List<Entry> entries) {
    }

    /** Log a product: {@code ref} = food id or {@code o<barcode>}; grams, or label servings when given. */
    /**
     * A diary entry from the Mini App: a product ({@code ref}: food id or {@code o<barcode>}) in grams or label servings,
     * or a recipe ({@code recipeId}, its latest ready version) in cooked grams; {@code date} ({@code YYYY-MM-DD}, default
     * the user's today) lets the calendar log to the selected day.
     */
    public record LogRequest(String ref, Double grams, Double servings, String meal, Long recipeId, String date) {

        public LogRequest(String ref, Double grams, Double servings, String meal) {
            this(ref, grams, servings, meal, null, null);
        }
    }

    /**
     * One line of the food search of the Mini App's "Add food": {@code kind} "recipe" (the user's own, logged by cooked
     * grams; {@code recipeId}) or "food" (a reference food or product; {@code ref} for {@code /foods/product} and
     * logging). {@code lastGrams}: the amount logged last time (recent items only).
     */
    public record SearchItem(String kind, String ref, Long recipeId, String name, String brand, String state,
                             String basisUnit, String source, NutrientValues per100, Double lastGrams) {
    }

    public record Logged(LocalDate date, List<Entry> entries) {
    }

    // --- recipes -------------------------------------------------------------------------------------

    public record Ingredient(long id, long foodId, String name, String state, double grams, NutrientValues per100,
                             NutrientValues values) {
        static Ingredient of(RecipeIngredient i) {
            return new Ingredient(i.id(), i.foodId(), i.foodName(), i.state() == null ? null : i.state().dbValue(),
                    i.grams(), NutrientValues.of(i.per100()), NutrientValues.of(i.per100().forGrams(i.grams())));
        }
    }

    /** A version; {@code ingredients} is null in lists. Ready versions are read-only. */
    public record Version(long id, long recipeId, String recipeName, int versionNo, String status, boolean weightOnly,
                          Double rawTotalGrams, Double cookedWeightGrams, Long cookwareId, Double grossWeightGrams,
                          Double tareGrams, NutrientValues totals, NutrientValues per100Cooked,
                          List<Ingredient> ingredients) {
        static Version of(RecipeVersion v, List<RecipeIngredient> ingredients) {
            return new Version(v.id(), v.recipeId(), v.recipeName(), v.versionNo(), v.status().dbValue(), v.weightOnly(),
                    v.rawTotalGrams(), v.cookedWeightGrams(), v.cookwareId(), v.grossWeightGrams(), v.tareGrams(),
                    NutrientValues.of(v.totals()), NutrientValues.of(v.per100Cooked()),
                    ingredients == null ? null : ingredients.stream().map(Ingredient::of).toList());
        }
    }

    public record RecipeSummary(long id, String name, Version latest) {
    }

    /** Recipes with a ready version, and the unfinished version being built (chat or Mini App), if any. */
    public record Recipes(List<RecipeSummary> recipes, Version draft) {
    }

    public record RecipeDetail(long id, String name, boolean archived, List<Version> versions, Version draft) {
    }

    public record NewRecipe(String name) {
    }

    public record AddIngredient(Long foodId, Double grams) {
    }

    public record SetGrams(Double grams) {
    }

    /**
     * Finish the unfinished version: {@code weightGrams} on the scale (gross in {@code cookwareId}, or net without
     * one); {@code rawGrams} only for a version without ingredients (weight-only recipe).
     */
    public record Cook(Double weightGrams, Long cookwareId, Double rawGrams) {
    }

    public record CookwareItem(long id, String name, double tareGrams) {
        static CookwareItem of(Cookware c) {
            return new CookwareItem(c.id(), c.name(), c.tareGrams());
        }
    }

    public record Food(long id, String name, String brand, String state, String basisUnit, String source,
                       NutrientValues per100) {
        static Food of(FoodItem f) {
            return new Food(f.id(), f.name(), f.brand(), f.state() == null ? null : f.state().dbValue(), f.basisUnit(),
                    f.source().dbValue(), NutrientValues.of(f.per100()));
        }
    }

    // --- barcode -------------------------------------------------------------------------------------

    public record Serving(double size, String unit, String description, NutrientValues perServing) {
    }

    /**
     * A barcode lookup: {@code found} false → only {@code gtin} (add it from the label in the chat). Open Food Facts
     * products carry their ODbL {@code attribution}.
     */
    public record ProductCard(boolean found, String gtin, String ref, String name, String brand, String source,
                              int confidence, String basisUnit, NutrientValues per100, Serving serving,
                              Double packageSize, String attribution) {

        static ProductCard notFound(String gtin) {
            return new ProductCard(false, Gtin.toEan13(gtin), null, null, null, null, 0, null, null, null, null, null);
        }

        /** A product chosen from search (no scanned barcode). */
        static ProductCard of(Product p, String offAttribution) {
            Serving serving = p.serving() == null ? null : new Serving(p.serving().size(), p.serving().unit(),
                    p.serving().description(), NutrientValues.of(p.serving().perServing()));
            return new ProductCard(true, null, p.ref().encode(), p.name(), p.brand(), p.source().dbValue(),
                    p.confidence(), p.basisUnit(), NutrientValues.of(p.per100()), serving, p.packageSize(),
                    p.openFoodFacts() ? offAttribution : null);
        }

        static ProductCard of(String gtin, Product p, String offAttribution) {
            Serving serving = p.serving() == null ? null : new Serving(p.serving().size(), p.serving().unit(),
                    p.serving().description(), NutrientValues.of(p.serving().perServing()));
            return new ProductCard(true, Gtin.toEan13(gtin), p.ref().encode(), p.name(), p.brand(),
                    p.source().dbValue(), p.confidence(), p.basisUnit(), NutrientValues.of(p.per100()), serving,
                    p.packageSize(), p.openFoodFacts() ? offAttribution : null);
        }
    }

    // --- settings ------------------------------------------------------------------------------------

    /** Changed settings; null fields stay as they are. */
    public record Settings(String lang, String timeZone, String unit, String trackingMode) {
    }

    public record Error(String error) {
    }
}
