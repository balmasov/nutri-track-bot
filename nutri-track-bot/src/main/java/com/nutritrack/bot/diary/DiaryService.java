package com.nutritrack.bot.diary;

import com.nutritrack.bot.diary.input.ParsedInput;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.NewEntry;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.recipe.RecipeMath;
import com.nutritrack.bot.recipe.RecipeRepository;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Diary operations. Every entry snapshots kcal/macros when it is logged (from the food's current
 * values); copies keep the snapshot of the copied entry; edits of the amount scale the snapshot, so
 * later changes of a food never rewrite history.
 */
@Service
public class DiaryService {

    public static final int UNDO_MINUTES = 5;
    public static final int RECENT_LIMIT = 10;
    public static final int FREQUENT_LIMIT = 5;
    public static final int FREQUENT_DAYS = 30;
    /** Stored description of a quick add (shown translated). */
    public static final String QUICK_ADD_DESCRIPTION = "Quick add";

    private final DiaryRepository repository;
    private final FoodRepository foods;
    private final RecipeRepository recipes;
    private final ProductCatalog catalog;
    private final UserProfileService profiles;
    private final TransactionTemplate tx;
    private final Clock clock;

    public DiaryService(DiaryRepository repository, FoodRepository foods, RecipeRepository recipes,
                        ProductCatalog catalog, UserProfileService profiles, TransactionTemplate tx, Clock clock) {
        this.repository = repository;
        this.foods = foods;
        this.recipes = recipes;
        this.catalog = catalog;
        this.profiles = profiles;
        this.tx = tx;
        this.clock = clock;
    }

    /** What one logging action produced (one confirmation, one Undo). */
    public record Logged(long batchId, LocalDate date, List<DiaryEntry> entries) {
    }

    public LocalDate today(long userId) {
        return profiles.getOrCreate(userId).today(clock);
    }

    public Meal defaultMeal(long userId) {
        return profiles.getOrCreate(userId).defaultMeal(clock);
    }

    public Clock clock() {
        return clock;
    }

    /** Nutrients of {@code grams} of a food (per 100 ml foods: grams = ml). */
    public static Nutrients snapshot(FoodItem food, double grams) {
        return food.per100().forGrams(grams);
    }

    public Logged logFood(long userId, long foodId, double grams, Meal meal) {
        FoodItem food = foods.findById(foodId).orElseThrow(() -> new IllegalArgumentException("No food " + foodId));
        return log(userId, today(userId), List.of(foodEntry(food, grams, meal, null)));
    }

    /**
     * Logs a product (a food, a user product or an Open Food Facts product): {@code servings} label
     * servings with the stored per-serving values, or {@code grams} with the per-100 values when
     * {@code servings} is null.
     */
    public Logged logProduct(long userId, Product product, Double grams, Double servings, Meal meal) {
        return logProduct(userId, today(userId), product, grams, servings, meal);
    }

    /** {@link #logProduct(long, Product, Double, Double, Meal)} on a given local day (Mini App calendar). */
    public Logged logProduct(long userId, LocalDate date, Product product, Double grams, Double servings, Meal meal) {
        return log(userId, date, List.of(productEntry(product, grams, servings, meal, null)));
    }

    /**
     * Logs {@code cookedGrams} of a ready recipe version; the snapshot is that version's share of the pot.
     */
    public Logged logRecipe(long userId, RecipeVersion version, double cookedGrams, Meal meal) {
        return logRecipe(userId, today(userId), version, cookedGrams, meal);
    }

    /** {@link #logRecipe(long, RecipeVersion, double, Meal)} on a given local day (Mini App calendar). */
    public Logged logRecipe(long userId, LocalDate date, RecipeVersion version, double cookedGrams, Meal meal) {
        return log(userId, date, List.of(recipeEntry(version, cookedGrams, meal, null)));
    }

    /** Logs an entry whose snapshot was computed by the caller (e.g. a cooked food logged by its raw weight). */
    public Logged logEntry(long userId, NewEntry entry) {
        return log(userId, today(userId), List.of(entry));
    }

    public Logged logQuickAdd(long userId, ParsedInput.QuickAdd quickAdd, Meal meal) {
        Nutrients nutrients = new Nutrients(quickAdd.kcal(), quickAdd.protein(), quickAdd.fat(), quickAdd.carbs(),
                null, null, null);
        return log(userId, today(userId), List.of(new NewEntry(meal, null, null, null, QUICK_ADD_DESCRIPTION, null,
                nutrients, FoodSource.USER.dbValue())));
    }

    /** Logs the food and amount of an earlier entry again (a quick add: its snapshot). */
    public Optional<Logged> repeat(long userId, long entryId, Meal meal) {
        return repository.find(userId, entryId).map(entry -> {
            if (entry.recipeVersionId() != null && entry.grams() != null) {
                Optional<RecipeVersion> latest = latestOf(userId, entry.recipeVersionId());
                if (latest.isPresent()) {
                    return log(userId, today(userId), List.of(recipeEntry(latest.get(), entry.grams(), meal, null)));
                }
            }
            Optional<Product> product = productOf(entry.foodId(), entry.offCode());
            if (product.isPresent() && entry.grams() != null) {
                return log(userId, today(userId),
                        List.of(productEntry(product.get(), entry.grams(), entry.servings(), meal, null)));
            }
            return copyEntries(userId, List.of(entry), meal);
        });
    }

    /** Copies a meal (or the whole day when {@code meal} is null) of {@code from} to today. */
    public Optional<Logged> copyToToday(long userId, LocalDate from, Meal meal, Meal toMeal) {
        List<DiaryEntry> entries = repository.day(userId, from).stream()
                .filter(e -> meal == null || e.meal() == meal)
                .toList();
        return entries.isEmpty() ? Optional.empty() : Optional.of(copyEntries(userId, entries, toMeal));
    }

    private Logged copyEntries(long userId, List<DiaryEntry> entries, Meal toMeal) {
        LocalDate today = today(userId);
        return tx.execute(status -> {
            long batch = repository.nextBatchId();
            repository.copy(userId, entries.stream().map(DiaryEntry::id).toList(), today, toMeal, batch);
            return new Logged(batch, today, repository.batch(userId, batch));
        });
    }

    public Optional<Logged> logSavedMeal(long userId, long savedMealId, Meal meal) {
        List<DiaryRepository.SavedMealItem> items = repository.savedMealItems(userId, savedMealId);
        List<NewEntry> entries = new ArrayList<>();
        for (DiaryRepository.SavedMealItem item : items) {
            if (item.foodId() != null || item.offCode() != null) {
                productOf(item.foodId(), item.offCode()).ifPresent(product ->
                        entries.add(productEntry(product, item.grams(), item.servings(), meal, savedMealId)));
            } else if (item.recipeVersionId() != null) {
                latestOf(userId, item.recipeVersionId()).ifPresent(version ->
                        entries.add(recipeEntry(version, item.grams(), meal, savedMealId)));
            }
        }
        return entries.isEmpty() ? Optional.empty() : Optional.of(log(userId, today(userId), entries));
    }

    /** Saves the food entries of a day's meal under a name; returns the number of items (0: nothing saved). */
    public int saveMeal(long userId, LocalDate date, Meal meal, String name) {
        List<DiaryRepository.SavedMealItem> items = repository.day(userId, date).stream()
                .filter(e -> e.meal() == meal && e.repeatable())
                .map(e -> new DiaryRepository.SavedMealItem(e.foodId(), e.recipeVersionId(), e.grams(), e.offCode(),
                        e.servings()))
                .toList();
        if (items.isEmpty()) {
            return 0;
        }
        tx.executeWithoutResult(status -> repository.createSavedMeal(userId, name, items));
        return items.size();
    }

    /** Undoes a logging action if it is less than {@value #UNDO_MINUTES} minutes old. */
    public List<DiaryEntry> undo(long userId, long batchId) {
        List<DiaryEntry> entries = repository.batch(userId, batchId);
        if (entries.isEmpty() || repository.undoBatch(userId, batchId, UNDO_MINUTES) == 0) {
            return List.of();
        }
        return entries;
    }

    /** Changes the amount of an entry by {@code deltaGrams} (at least 1 g remains), scaling its snapshot. */
    public Optional<DiaryEntry> adjustGrams(long userId, long entryId, double deltaGrams) {
        Optional<DiaryEntry> found = repository.find(userId, entryId);
        if (found.isEmpty() || found.get().grams() == null) {
            return found;
        }
        DiaryEntry e = found.get();
        double grams = Math.max(1, round1(e.grams() + deltaGrams));
        double factor = grams / e.grams();
        repository.updateAmount(userId, entryId, grams, scale(e.kcal(), factor), scale(e.protein(), factor),
                scale(e.fat(), factor), scale(e.carbs(), factor));
        return repository.find(userId, entryId);
    }

    public Optional<DiaryEntry> changeMeal(long userId, long entryId, Meal meal) {
        repository.updateMeal(userId, entryId, meal);
        return repository.find(userId, entryId);
    }

    public Optional<DiaryEntry> delete(long userId, long entryId) {
        Optional<DiaryEntry> entry = repository.find(userId, entryId);
        entry.ifPresent(e -> repository.softDelete(userId, entryId));
        return entry;
    }

    public Optional<DiaryEntry> entry(long userId, long entryId) {
        return repository.find(userId, entryId);
    }

    public List<DiaryEntry> day(long userId, LocalDate date) {
        return repository.day(userId, date);
    }

    /** Daily totals of a date range (Mini App calendar); days without entries are absent. */
    public List<DiaryRepository.DayTotal> dayTotals(long userId, LocalDate from, LocalDate to) {
        return repository.dayTotals(userId, from, to);
    }

    public List<RepeatCandidate> recent(long userId) {
        return repository.recentFoods(userId, RECENT_LIMIT);
    }

    public List<RepeatCandidate> frequent(long userId) {
        return repository.frequentFoods(userId, today(userId).minusDays(FREQUENT_DAYS), FREQUENT_LIMIT);
    }

    /** Lite mode lists only energy-dense foods, products and recipes (more items are scanned to fill the list). */
    static final int LITE_SCAN_FACTOR = 5;

    public List<RepeatCandidate> recent(long userId, boolean lite) {
        return lite ? energyDense(repository.recentFoods(userId, RECENT_LIMIT * LITE_SCAN_FACTOR), RECENT_LIMIT)
                : recent(userId);
    }

    public List<RepeatCandidate> frequent(long userId, boolean lite) {
        return lite ? energyDense(repository.frequentFoods(userId, today(userId).minusDays(FREQUENT_DAYS),
                FREQUENT_LIMIT * LITE_SCAN_FACTOR), FREQUENT_LIMIT) : frequent(userId);
    }

    public static List<RepeatCandidate> energyDense(List<RepeatCandidate> candidates, int limit) {
        return candidates.stream().filter(RepeatCandidate::energyDense).limit(limit).toList();
    }

    private Logged log(long userId, LocalDate date, List<NewEntry> entries) {
        return tx.execute(status -> {
            long batch = repository.nextBatchId();
            for (NewEntry entry : entries) {
                repository.insert(userId, date, batch, entry);
            }
            return new Logged(batch, date, repository.batch(userId, batch));
        });
    }

    /**
     * The latest ready version of the recipe that {@code versionId} belongs to (a repeat logs this
     * week's pot, not the one cooked when the entry was made); empty for weight-only or unknown recipes.
     */
    private Optional<RecipeVersion> latestOf(long userId, long versionId) {
        return recipes.version(userId, versionId)
                .flatMap(v -> recipes.latestReady(userId, v.recipeId()))
                .filter(RecipeVersion::loggable);
    }

    /** Diary entry for {@code cookedGrams} of a recipe version (no rounding of the amount). */
    public static NewEntry recipeEntry(RecipeVersion version, double cookedGrams, Meal meal, Long savedMealId) {
        if (!version.loggable()) {
            throw new IllegalArgumentException("Recipe version " + version.id() + " has no calories to log");
        }
        Nutrients n = RecipeMath.portion(version.totals(), cookedGrams, version.cookedWeightGrams());
        return new NewEntry(meal, null, version.id(), savedMealId, version.recipeName(), cookedGrams, n,
                FoodSource.USER.dbValue());
    }

    private Optional<Product> productOf(Long foodId, String offCode) {
        if (foodId != null) {
            return catalog.find(ProductRef.food(foodId));
        }
        return offCode == null ? Optional.empty() : catalog.find(ProductRef.off(offCode));
    }

    /**
     * Diary entry for a product: with {@code servings} (and a label serving) the snapshot is the stored
     * per-serving values × servings and grams = servings × serving size; otherwise per 100 g × grams.
     */
    public static NewEntry productEntry(Product product, Double grams, Double servings, Meal meal, Long savedMealId) {
        Nutrients n;
        double amount;
        Double loggedServings = null;
        if (servings != null && servings > 0 && product.serving() != null) {
            loggedServings = servings;
            n = product.forServings(servings);
            amount = round1(servings * product.serving().size());
        } else {
            if (grams == null || grams <= 0) {
                throw new IllegalArgumentException("No amount for " + product.ref().encode());
            }
            amount = round1(grams);
            n = product.forGrams(amount);
        }
        return new NewEntry(meal, product.foodId(), null, savedMealId, product.diaryName(), amount, n,
                product.source().dbValue(), product.offCode(), loggedServings);
    }

    private static NewEntry foodEntry(FoodItem food, double grams, Meal meal, Long savedMealId) {
        String description = food.brand() == null
                || food.name().toLowerCase(java.util.Locale.ROOT).contains(food.brand().toLowerCase(java.util.Locale.ROOT))
                ? food.name() : food.brand() + " " + food.name();
        return new NewEntry(meal, food.id(), null, savedMealId, description, round1(grams), snapshot(food, round1(grams)),
                food.source().dbValue());
    }

    static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private static Double scale(Double value, double factor) {
        return value == null ? null : value * factor;
    }
}
