package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.FoodMatchPicker;
import com.nutritrack.bot.diary.input.AmountUnit;
import com.nutritrack.bot.diary.input.DiaryInputParser;
import com.nutritrack.bot.diary.input.ParsedInput;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodPortion;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.product.Product;
import com.nutritrack.bot.food.product.ProductCatalog;
import com.nutritrack.bot.food.product.ProductRef;
import com.nutritrack.bot.food.rawcooked.RawCookedService;
import com.nutritrack.bot.food.search.FoodHit;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.recipe.RecipeSearchProvider;
import com.nutritrack.bot.recipe.bot.RecipeBotService;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Logging from free text: parse → search → draft card (one confident match) or result buttons
 * (ambiguous). Asks "raw or cooked?" when the food has both variants and the text does not say which,
 * and offers portion buttons when no amount was given.
 */
@Service
public class LogBotService {

    public static final String FEATURE = "log";
    public static final String PICK = "pick";
    public static final String NEW = "new";
    public static final String DRAFT = "d";
    public static final String ALTERNATIVES = "alt";
    public static final String CONFIRM = "ok";

    static final int RESULT_LIMIT = 8;
    static final int PORTION_LIMIT = 6;

    private final DiaryService diary;
    private final DiaryRepository repository;
    private final DiaryBotService screens;
    private final FoodSearchService search;
    private final FoodRepository foods;
    private final RawCookedService rawCooked;
    private final FoodBotService foodBot;
    private final UserProfileService profiles;
    private final RecipeBotService recipes;
    private final ProductCatalog catalog;
    private final DiaryTexts t;

    public LogBotService(DiaryService diary, DiaryRepository repository, DiaryBotService screens,
                         FoodSearchService search, FoodRepository foods, RawCookedService rawCooked,
                         FoodBotService foodBot, UserProfileService profiles, RecipeBotService recipes,
                         ProductCatalog catalog, DiaryTexts t) {
        this.catalog = catalog;
        this.diary = diary;
        this.repository = repository;
        this.screens = screens;
        this.search = search;
        this.foods = foods;
        this.rawCooked = rawCooked;
        this.foodBot = foodBot;
        this.profiles = profiles;
        this.recipes = recipes;
        this.t = t;
    }

    /** A free-text message in the main menu. */
    public Screen fromText(long userId, Locale locale, String text) {
        UserProfile profile = profiles.getOrCreate(userId);
        Optional<ParsedInput> parsed = DiaryInputParser.parse(text);
        if (parsed.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_NOT_UNDERSTOOD, locale));
        }
        return switch (parsed.get()) {
            case ParsedInput.QuickAdd quickAdd -> screens.confirmation(profile, locale,
                    diary.logQuickAdd(userId, quickAdd, profile.defaultMeal(diary.clock())));
            case ParsedInput.FoodRequest request -> foodRequest(profile, locale, request);
        };
    }

    private Screen foodRequest(UserProfile profile, Locale locale, ParsedInput.FoodRequest request) {
        long userId = profile.userId();
        SearchQuery query = SearchQuery.parse(request.query());
        if (query.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_NOT_UNDERSTOOD, locale));
        }
        repository.setPendingLog(userId, request.query(), request.amount(), request.unit().name());

        // The user's own recipe of exactly this name wins (recipes come first in the results).
        List<FoodSearchResult> results = search.search(userId, query, locale, RESULT_LIMIT);
        if (!results.isEmpty() && results.get(0).type() == FoodSearchResult.Type.USER_RECIPE
                && RecipeSearchProvider.exact(results.get(0).name(), query)) {
            return recipes.fromSearch(profile, locale, results.get(0).id(), request.amount(), request.unit(),
                    query.desiredState());
        }
        Optional<Long> learned = repository.choice(userId, SearchQuery.normalize(request.query()));
        if (learned.isPresent()) {
            return amountScreen(profile, locale, learned.get(), request.amount(), request.unit(), true);
        }
        if (results.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_NOT_FOUND, locale, request.query()));
        }
        Optional<FoodHit> confident = FoodMatchPicker.pick(search.referenceFoods(query, RESULT_LIMIT), query.desiredState());
        if (confident.isPresent() && results.get(0).type() == FoodSearchResult.Type.REFERENCE_FOOD
                && confident.get().food().id() == results.get(0).id()) {
            long foodId = confident.get().food().id();
            if (query.desiredState() == null) {
                Optional<RawCookedService.Variants> variants = rawCooked.variants(foodId);
                if (variants.isPresent()) {
                    return rawOrCooked(locale, request.query(), variants.get());
                }
            }
            return amountScreen(profile, locale, foodId, request.amount(), request.unit(), true);
        }
        return choices(locale, request.query(), results);
    }

    /** Result buttons for an ambiguous name. */
    Screen choices(Locale locale, String query, List<FoodSearchResult> results) {
        Screen.Rows rows = new Screen.Rows();
        for (FoodSearchResult result : results) {
            rows.row(Screen.button(foodBot.buttonText(result, locale), result.type() == FoodSearchResult.Type.USER_RECIPE
                    ? CallbackData.of(RecipeBotService.FEATURE, RecipeBotService.PICK, result.id())
                    : CallbackData.of(FEATURE, PICK, result.id())));
        }
        return new Screen(t.msg(MessageKey.LOG_CHOOSE, locale, query), rows.build());
    }

    Screen rawOrCooked(Locale locale, String query, RawCookedService.Variants variants) {
        Screen.Rows rows = new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.LOG_BUTTON_RAW, locale), CallbackData.of(FEATURE, PICK, variants.rawFoodId())),
                        Screen.button(t.msg(MessageKey.LOG_BUTTON_COOKED, locale),
                                CallbackData.of(FEATURE, PICK, variants.cookedFoodId())))
                .row(Screen.button(t.msg(MessageKey.LOG_BUTTON_CHANGE_FOOD, locale), CallbackData.of(FEATURE, ALTERNATIVES)));
        return new Screen(t.msg(MessageKey.LOG_RAW_OR_COOKED, locale, query), rows.build());
    }

    /** The draft card when the amount is known, otherwise portion buttons. */
    public Screen amountScreen(UserProfile profile, Locale locale, long foodId, Double amount, AmountUnit unit,
                               boolean canChangeFood) {
        Optional<FoodItem> found = foods.findById(foodId);
        if (found.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale));
        }
        FoodItem food = found.get();
        Meal meal = profile.defaultMeal(diary.clock());
        boolean approx = unit.liquid() && !"ml".equals(food.basisUnit());
        Double grams = switch (unit) {
            case GRAM, ML -> amount;
            case OUNCE -> amount == null ? null : Units.ouncesToGrams(amount);
            case FLUID_OUNCE -> amount == null ? null : Units.fluidOuncesToMl(amount);
            case COUNT -> amount == null ? null
                    : foods.defaultPortion(foodId).map(p -> p.gramWeight() * amount).orElse(null);
            case NONE -> null;
        };
        if (grams == null || grams <= 0) {
            return portions(profile, locale, food, meal, canChangeFood);
        }
        return draft(profile, locale, catalog.of(food), new Draft(foodId, grams, meal, approx), canChangeFood);
    }

    /** Portion buttons ("1 cup — 158 g") of a food. */
    Screen portions(UserProfile profile, Locale locale, FoodItem food, Meal meal, boolean canChangeFood) {
        DisplayUnit unit = profile.displayUnit();
        Screen.Rows rows = new Screen.Rows();
        List<FoodPortion> portions = foods.portions(food.id());
        for (FoodPortion portion : portions.subList(0, Math.min(PORTION_LIMIT, portions.size()))) {
            rows.row(Screen.button(DiaryTexts.shorten(portion.description(), DiaryTexts.BUTTON_NAME_MAX) + " — "
                            + t.amount(portion.gramWeight(), unit, locale),
                    CallbackData.of(FEATURE, DRAFT, new Draft(food.id(), portion.gramWeight(), meal, false).encode())));
        }
        double standard = unit == DisplayUnit.OZ ? Units.ouncesToGrams(1) : 100;
        rows.row(Screen.button(t.amount(standard, unit, locale),
                CallbackData.of(FEATURE, DRAFT, new Draft(food.id(), standard, meal, false).encode())));
        if (canChangeFood) {
            rows.row(Screen.button(t.msg(MessageKey.LOG_BUTTON_CHANGE_FOOD, locale), CallbackData.of(FEATURE, ALTERNATIVES)));
        }
        return new Screen(t.msg(MessageKey.LOG_HOW_MUCH, locale, foodName(food, locale)), rows.build());
    }

    /**
     * The draft card: ✅ Log, ±, meal, change food. A servings draft (from a scanned product) shows the
     * label serving and changes by ½ serving; Open Food Facts products carry the lower-confidence tag
     * and the ODbL attribution.
     */
    public Screen draft(UserProfile profile, Locale locale, Product product, Draft draft, boolean canChangeFood) {
        DisplayUnit unit = profile.displayUnit();
        boolean servings = draft.servings() && product.serving() != null;
        Draft shown = draft.servings() && !servings
                ? draft.withGrams(fallbackGrams(product, draft.amount())) : draft;
        Nutrients n = servings ? product.forServings(shown.amount()) : product.forGrams(shown.grams());
        String amount = servings
                ? t.servings(shown.amount(), product.serving().size(), product.serving().unit(), unit, locale)
                : t.amount(shown.grams(), unit, locale);
        StringBuilder text = new StringBuilder(productName(product, locale)).append('\n')
                .append(shown.approx() ? "≈" : "").append(amount)
                .append(" · ").append(t.meal(shown.meal(), locale)).append('\n')
                .append(t.nutrients(profile.lite(), n.kcal(), n.protein(), n.fat(), n.carbs(), locale));
        if (shown.approx()) {
            text.append('\n').append(t.msg(MessageKey.LOG_APPROX, locale));
        }
        if (product.openFoodFacts()) {
            text.append('\n').append(t.msg(MessageKey.FOOD_OFF_ATTRIBUTION, locale));
        }
        Screen.Rows rows = new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.LOG_BUTTON_LOG, locale), CallbackData.of(FEATURE, CONFIRM, shown.encode())));
        List<InlineKeyboardButton> deltas = new ArrayList<>();
        if (servings) {
            for (double delta : new double[]{-0.5, 0.5}) {
                double next = Math.max(Draft.MIN_SERVINGS, shown.amount() + delta);
                deltas.add(Screen.button(t.servingsDelta(delta, locale),
                        CallbackData.of(FEATURE, DRAFT, shown.withServings(next).encode())));
            }
        } else {
            for (double delta : DiaryBotService.deltas(unit)) {
                double grams = shown.grams() + Units.toGrams(delta, unit);
                deltas.add(Screen.button(t.delta(delta, unit, locale),
                        CallbackData.of(FEATURE, DRAFT, shown.withGrams(grams).encode())));
            }
        }
        rows.row(deltas);
        Draft draftForMeals = shown;
        rows.row(screens.mealButtons(locale, shown.meal(),
                m -> CallbackData.of(FEATURE, DRAFT, draftForMeals.withMeal(m).encode())));
        if (canChangeFood) {
            rows.row(Screen.button(t.msg(MessageKey.LOG_BUTTON_CHANGE_FOOD, locale), CallbackData.of(FEATURE, ALTERNATIVES)));
        }
        return new Screen(text.toString(), rows.build());
    }

    public Screen draft(UserProfile profile, Locale locale, Draft draft, boolean canChangeFood) {
        return catalog.find(draft.item())
                .map(product -> draft(profile, locale, product, draft, canChangeFood))
                .orElseGet(() -> Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale)));
    }

    /** Servings of a product without a usable label serving: 100 g per "serving" is never guessed. */
    private static double fallbackGrams(Product product, double servings) {
        return product.hasPackage() ? product.packageSize() : 100;
    }

    /** Result buttons for the last typed food name. */
    public Screen alternatives(long userId, Locale locale) {
        Optional<String> query = repository.pending(userId).map(DiaryRepository.Pending::logQuery);
        if (query.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale));
        }
        List<FoodSearchResult> results = search.search(userId, query.get(), locale, RESULT_LIMIT);
        return results.isEmpty() ? Screen.text(t.msg(MessageKey.LOG_NOT_FOUND, locale, query.get()))
                : choices(locale, query.get(), results);
    }

    /** A result button: the food with the amount typed last. */
    public Screen picked(long userId, Locale locale, long foodId) {
        UserProfile profile = profiles.getOrCreate(userId);
        Optional<DiaryRepository.Pending> pending = repository.pending(userId).filter(p -> p.logQuery() != null);
        AmountUnit unit = pending.map(p -> p.logUnit() == null ? AmountUnit.NONE : AmountUnit.valueOf(p.logUnit()))
                .orElse(AmountUnit.NONE);
        Double amount = pending.map(DiaryRepository.Pending::logAmount).orElse(null);
        return amountScreen(profile, locale, foodId, amount, unit, pending.isPresent());
    }

    /** "Log" on a food card: no amount yet. */
    public Screen fromCard(long userId, Locale locale, long foodId) {
        repository.setPendingLog(userId, null, null, null);
        return amountScreen(profiles.getOrCreate(userId), locale, foodId, null, AmountUnit.NONE, false);
    }

    /** ✅ Log: saves the entry; the typed name now picks this food directly next time. */
    public Screen confirm(long userId, Locale locale, Draft draft) {
        UserProfile profile = profiles.getOrCreate(userId);
        Optional<Product> product = catalog.find(draft.item());
        if (product.isEmpty()) {
            return Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale));
        }
        boolean servings = draft.servings() && product.get().serving() != null;
        DiaryService.Logged logged = servings
                ? diary.logProduct(userId, product.get(), null, draft.amount(), draft.meal())
                : diary.logProduct(userId, product.get(),
                draft.servings() ? fallbackGrams(product.get(), draft.amount()) : draft.grams(), null, draft.meal());
        repository.pending(userId).map(DiaryRepository.Pending::logQuery).ifPresent(query -> {
            if (draft.item() instanceof ProductRef.Food food) {
                repository.saveChoice(userId, SearchQuery.normalize(query), food.foodId());
            }
            repository.setPendingLog(userId, null, null, null);
        });
        return screens.confirmation(profile, locale, logged);
    }

    public boolean canChangeFood(long userId) {
        return repository.pending(userId).map(DiaryRepository.Pending::logQuery).isPresent();
    }

    /** "Name · packaged", plus "lower confidence" for Open Food Facts. */
    private String productName(Product product, Locale locale) {
        String tag = foodBot.stateTag(product.state(), product.source(), locale);
        String name = product.name();
        String result = tag == null ? name : name + " · " + tag;
        return product.openFoodFacts() ? result + " · " + t.msg(MessageKey.FOOD_TAG_LOWER_CONFIDENCE, locale) : result;
    }

    private String foodName(FoodItem food, Locale locale) {
        String tag = foodBot.stateTag(food.state(), food.source(), locale);
        return tag == null ? food.name() : food.name() + " · " + tag;
    }
}
