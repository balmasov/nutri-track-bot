package com.nutritrack.bot.recipe;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.rawcooked.RawCookedService;
import com.nutritrack.bot.recipe.model.Cookware;
import com.nutritrack.bot.recipe.model.Recipe;
import com.nutritrack.bot.recipe.model.RecipeIngredient;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.recipe.model.VersionStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;

/**
 * Batch recipes: a recipe is cooked in versions. A new recipe, "Edit" and "Cook again" each build one
 * new version (draft → cooking → ready); a ready version is never changed, so diary entries that
 * point at it keep their meaning. A user has at most one unfinished version at a time (the one in
 * {@code recipe_pending}); starting another drops the previous one.
 */
@Service
public class RecipeService {

    public static final int NAME_MAX = 64;

    private final RecipeRepository repository;
    private final DiaryService diary;
    private final RawCookedService rawCooked;
    private final TransactionTemplate tx;

    public RecipeService(RecipeRepository repository, DiaryService diary, RawCookedService rawCooked,
                         TransactionTemplate tx) {
        this.repository = repository;
        this.diary = diary;
        this.rawCooked = rawCooked;
        this.tx = tx;
    }

    /** What the dialog asks after the ingredients are done. */
    public enum Next {
        /** No ingredients: a weight-only recipe needs the raw weight first. */
        RAW_WEIGHT,
        /** Choose the cookware (or none), then the cooked weight. */
        COOKWARE
    }

    // --- building a version --------------------------------------------------------------------------

    /** New recipe: a draft version 1 that the user adds ingredients to. */
    public RecipeVersion start(long userId, String name) {
        return tx.execute(status -> {
            dropUnfinished(userId);
            long recipeId = repository.createRecipe(userId, name);
            long versionId = repository.createVersion(recipeId, VersionStatus.DRAFT);
            repository.setPendingVersion(userId, versionId, null);
            return repository.version(userId, versionId).orElseThrow();
        });
    }

    /** Edit: a new draft version with the latest version's ingredients (the cooked weight is entered again). */
    public Optional<RecipeVersion> edit(long userId, long recipeId) {
        return newVersionFrom(userId, recipeId, VersionStatus.DRAFT);
    }

    /**
     * Cook again: a new version with the latest version's ingredients, waiting for the cooked weight
     * (in the same cookware as last time). A weight-only recipe asks for the raw weight first.
     */
    public Optional<RecipeVersion> cookAgain(long userId, long recipeId) {
        return newVersionFrom(userId, recipeId, VersionStatus.COOKING);
    }

    private Optional<RecipeVersion> newVersionFrom(long userId, long recipeId, VersionStatus status) {
        return tx.execute(s -> {
            Optional<RecipeVersion> latest = repository.latestReady(userId, recipeId);
            if (latest.isEmpty()) {
                return Optional.<RecipeVersion>empty();
            }
            dropUnfinished(userId);
            RecipeVersion from = latest.get();
            boolean weightOnly = from.weightOnly();
            long versionId = repository.createVersion(recipeId, weightOnly ? VersionStatus.DRAFT : status);
            repository.copyIngredients(from.id(), versionId);
            Long cookware = from.cookwareId() != null && repository.cookware(userId, from.cookwareId()).isPresent()
                    ? from.cookwareId() : null;
            repository.setPendingVersion(userId, versionId, cookware);
            return repository.version(userId, versionId);
        });
    }

    /** The unfinished version of the dialog in progress. */
    public Optional<RecipeVersion> current(long userId) {
        return repository.pending(userId)
                .map(RecipeRepository.Pending::versionId)
                .flatMap(id -> repository.version(userId, id))
                .filter(v -> !v.ready());
    }

    public Optional<Long> currentCookware(long userId) {
        return repository.pending(userId).map(RecipeRepository.Pending::cookwareId);
    }

    public List<RecipeIngredient> ingredients(long versionId) {
        return repository.ingredients(versionId);
    }

    public Optional<RecipeIngredient> addIngredient(long userId, long foodId, double grams) {
        return current(userId).map(v -> {
            long id = repository.addIngredient(v.id(), foodId, grams);
            return repository.ingredient(v.id(), id).orElseThrow();
        });
    }

    /** Changes an ingredient's amount by {@code deltaGrams} (at least 1 g remains). */
    public Optional<RecipeIngredient> adjustIngredient(long userId, long ingredientId, double deltaGrams) {
        return current(userId).flatMap(v -> repository.ingredient(v.id(), ingredientId).map(i -> {
            repository.updateIngredient(v.id(), i.id(), i.foodId(), Math.max(1, i.grams() + deltaGrams));
            return repository.ingredient(v.id(), i.id()).orElseThrow();
        }));
    }

    /** Switches an ingredient between the raw (dry) and the cooked variant of its food, same amount. */
    public Optional<RecipeIngredient> switchState(long userId, long ingredientId) {
        return current(userId).flatMap(v -> repository.ingredient(v.id(), ingredientId).flatMap(i ->
                rawCooked.variants(i.foodId()).map(variants -> {
                    long other = variants.rawFoodId() == i.foodId() ? variants.cookedFoodId() : variants.rawFoodId();
                    repository.updateIngredient(v.id(), i.id(), other, i.grams());
                    return repository.ingredient(v.id(), i.id()).orElseThrow();
                })));
    }

    /** Whether the ingredient's food has a raw/cooked counterpart to switch to. */
    public boolean canSwitchState(long foodId) {
        return rawCooked.variants(foodId).isPresent();
    }

    public void removeIngredient(long userId, long ingredientId) {
        current(userId).ifPresent(v -> repository.deleteIngredient(v.id(), ingredientId));
    }

    /** "Done" with the ingredients. */
    public Optional<Next> finishIngredients(long userId) {
        return current(userId).map(v -> {
            if (repository.ingredients(v.id()).isEmpty()) {
                return Next.RAW_WEIGHT;
            }
            repository.setStatus(v.id(), VersionStatus.COOKING);
            return Next.COOKWARE;
        });
    }

    /** Raw weight of a weight-only version (no ingredients). */
    public Optional<RecipeVersion> setRawWeight(long userId, double rawGrams) {
        return current(userId).map(v -> {
            repository.setRawTotal(v.id(), rawGrams);
            repository.setStatus(v.id(), VersionStatus.COOKING);
            return repository.version(userId, v.id()).orElseThrow();
        });
    }

    /** The cookware the cooked dish is weighed in; null: the user enters the net weight. */
    public void chooseCookware(long userId, Long cookwareId) {
        current(userId).ifPresent(v -> repository.setPendingVersion(userId, v.id(),
                cookwareId == null ? null : repository.cookware(userId, cookwareId).map(Cookware::id).orElse(null)));
    }

    /**
     * The weight on the scale: gross (dish in the chosen cookware, tare subtracted) or net when no
     * cookware is chosen. Computes the version's totals and values per 100 g cooked and marks it
     * ready; a single-ingredient recipe also records the measured yield of that food.
     *
     * @throws IllegalArgumentException when the weight is not more than the cookware's tare
     */
    public Optional<RecipeVersion> finishCooking(long userId, double scaleGrams, boolean ignoreCookware) {
        Optional<RecipeVersion> current = current(userId);
        if (current.isEmpty()) {
            return Optional.empty();
        }
        RecipeVersion v = current.get();
        Optional<Cookware> cookware = ignoreCookware ? Optional.empty()
                : currentCookware(userId).flatMap(id -> repository.cookware(userId, id));
        Double tare = cookware.map(Cookware::tareGrams).orElse(null);
        double cooked = RecipeMath.cookedWeight(scaleGrams, tare);
        List<RecipeMath.Ingredient> ingredients = repository.ingredients(v.id()).stream()
                .map(i -> new RecipeMath.Ingredient(i.foodId(), i.grams(), i.per100(), i.state()))
                .toList();
        return tx.execute(s -> {
            if (ingredients.isEmpty()) {
                if (v.rawTotalGrams() == null) {
                    throw new IllegalStateException("Weight-only version " + v.id() + " has no raw weight");
                }
                repository.markReady(v.id(), v.rawTotalGrams(), cooked, cookware.map(Cookware::id).orElse(null),
                        cookware.isPresent() ? scaleGrams : null, tare, null, null, true);
            } else {
                Nutrients totals = RecipeMath.totals(ingredients);
                Double rawTotal = RecipeMath.rawTotal(ingredients);
                repository.markReady(v.id(), rawTotal == null ? cooked : rawTotal, cooked,
                        cookware.map(Cookware::id).orElse(null), cookware.isPresent() ? scaleGrams : null, tare,
                        totals, RecipeMath.per100Cooked(totals, cooked), false);
                RecipeMath.singleFood(ingredients).ifPresent(single ->
                        repository.recordYield(userId, single.foodId(), RecipeMath.yield(cooked, single.grams()), v.id(),
                                diary.clock().instant()));
            }
            repository.setPendingVersion(userId, null, null);
            return repository.version(userId, v.id());
        });
    }

    /** /cancel: drops the unfinished version (and a new recipe that has no other version). */
    public void cancel(long userId) {
        tx.executeWithoutResult(s -> {
            dropUnfinished(userId);
            repository.setPendingVersion(userId, null, null);
        });
    }

    private void dropUnfinished(long userId) {
        for (RecipeVersion v : repository.unfinished(userId)) {
            repository.deleteVersion(v.id());
            if (!repository.hasVersions(v.recipeId())) {
                repository.deleteRecipe(v.recipeId());
            }
        }
    }

    // --- recipes -------------------------------------------------------------------------------------

    public List<RecipeRepository.Listed> recipes(long userId) {
        return repository.activeRecipes(userId);
    }

    public Optional<Recipe> recipe(long userId, long recipeId) {
        return repository.recipe(userId, recipeId);
    }

    public Optional<RecipeVersion> latest(long userId, long recipeId) {
        return repository.latestReady(userId, recipeId);
    }

    /** Every version of a recipe (ready ones and the unfinished one), newest first. */
    public List<RecipeVersion> versions(long userId, long recipeId) {
        return repository.versions(userId, recipeId);
    }

    /**
     * Sets the amount of an ingredient of the unfinished version (at least 1 g); empty when there is no
     * unfinished version or it has no such ingredient. Ready versions are never changed.
     */
    public Optional<RecipeIngredient> setIngredientGrams(long userId, long ingredientId, double grams) {
        return current(userId).flatMap(v -> repository.ingredient(v.id(), ingredientId).map(i -> {
            repository.updateIngredient(v.id(), i.id(), i.foodId(), Math.max(1, grams));
            return repository.ingredient(v.id(), i.id()).orElseThrow();
        }));
    }

    public Optional<RecipeVersion> version(long userId, long versionId) {
        return repository.version(userId, versionId);
    }

    public void archive(long userId, long recipeId) {
        repository.archive(userId, recipeId);
    }

    // --- logging portions ----------------------------------------------------------------------------

    /** A portion about to be logged: cooked grams of a version (and the raw-equivalent grams if given so). */
    public record Portion(RecipeVersion version, double cookedGrams, Double rawGrams) {
    }

    public static Portion cooked(RecipeVersion v, double cookedGrams) {
        return new Portion(v, cookedGrams, null);
    }

    /** {@code rawGrams} "as raw": the same share of the pot as the original bot's raw → cooked answer. */
    public static Portion raw(RecipeVersion v, double rawGrams) {
        return new Portion(v, RecipeMath.cookedGramsForRaw(rawGrams, v.rawTotalGrams(), v.cookedWeightGrams()), rawGrams);
    }

    public static Portion fraction(RecipeVersion v, double fraction) {
        return new Portion(v, RecipeMath.fractionGrams(fraction, v.cookedWeightGrams()), null);
    }

    /** Logs a portion of a version that has calories. */
    public DiaryService.Logged log(long userId, Portion portion, Meal meal) {
        return diary.logRecipe(userId, portion.version(), portion.cookedGrams(), meal);
    }

    // --- cookware ------------------------------------------------------------------------------------

    public List<Cookware> cookware(long userId) {
        return repository.cookware(userId);
    }

    public Optional<Cookware> cookware(long userId, long cookwareId) {
        return repository.cookware(userId, cookwareId);
    }

    public long addCookware(long userId, String name, double tareGrams) {
        return repository.addCookware(userId, name, tareGrams);
    }

    public void deleteCookware(long userId, long cookwareId) {
        repository.deleteCookware(userId, cookwareId);
    }
}
