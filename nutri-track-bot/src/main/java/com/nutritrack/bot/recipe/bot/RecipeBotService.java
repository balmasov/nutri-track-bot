package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.FoodMatchPicker;
import com.nutritrack.bot.diary.bot.DiaryBotService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.input.AmountUnit;
import com.nutritrack.bot.diary.input.DiaryInputParser;
import com.nutritrack.bot.diary.input.ParsedInput;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.rawcooked.RawCookedService;
import com.nutritrack.bot.food.search.FoodHit;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.recipe.RecipeMath;
import com.nutritrack.bot.recipe.RecipeRepository;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.Cookware;
import com.nutritrack.bot.recipe.model.Recipe;
import com.nutritrack.bot.recipe.model.RecipeIngredient;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Telegram screens of batch recipes: the Recipes list, the recipe card, logging a portion (cooked
 * grams, raw-equivalent grams or a part of the pot), building a version (ingredients → cookware →
 * weight), the free-text draft of a recipe portion and the cookware list.
 */
@Service
public class RecipeBotService {

    public static final String FEATURE = "rcp";
    public static final String LIST = "list";
    public static final String NEW = "new";
    public static final String CARD = "card";
    public static final String LOG = "log";
    public static final String FRACTION = "fr";
    public static final String PORTION_COOKED = "pc";
    public static final String PORTION_RAW = "pr";
    public static final String COOK_AGAIN = "again";
    public static final String EDIT = "edit";
    public static final String ARCHIVE = "arch";
    public static final String INGREDIENT_PICK = "ing";
    public static final String INGREDIENTS = "ings";
    public static final String INGREDIENT = "ie";
    public static final String INGREDIENT_ADJUST = "ia";
    public static final String INGREDIENT_SWITCH = "isw";
    public static final String INGREDIENT_REMOVE = "idel";
    public static final String DONE = "done";
    public static final String POT = "pot";
    public static final String NEW_POT = "newpot";
    public static final String SAME_WEIGHT = "same";
    public static final String CANCEL = "cancel";
    public static final String DRAFT = "d";
    public static final String CONFIRM = "ok";
    public static final String PICK = "pk";

    /** Parts of the pot offered as buttons, with their callback codes. */
    enum Fraction {
        QUARTER("q", 0.25, "¼"),
        THIRD("t", 1.0 / 3, "⅓"),
        HALF("h", 0.5, "½"),
        WHOLE("w", 1.0, "1");

        final String code;
        final double value;
        final String label;

        Fraction(String code, double value, String label) {
            this.code = code;
            this.value = value;
            this.label = label;
        }

        static Optional<Fraction> fromCode(String code) {
            for (Fraction f : values()) {
                if (f.code.equals(code)) {
                    return Optional.of(f);
                }
            }
            return Optional.empty();
        }
    }

    static final int RESULT_LIMIT = 8;

    private final RecipeService recipes;
    private final DiaryService diary;
    private final DiaryBotService diaryScreens;
    private final FoodSearchService search;
    private final FoodRepository foods;
    private final RawCookedService rawCooked;
    private final FoodBotService foodBot;
    private final DiaryTexts t;

    public RecipeBotService(RecipeService recipes, DiaryService diary, DiaryBotService diaryScreens,
                            FoodSearchService search, FoodRepository foods, RawCookedService rawCooked,
                            FoodBotService foodBot, DiaryTexts t) {
        this.recipes = recipes;
        this.diary = diary;
        this.diaryScreens = diaryScreens;
        this.search = search;
        this.foods = foods;
        this.rawCooked = rawCooked;
        this.foodBot = foodBot;
        this.t = t;
    }

    // --- recipes list and card -----------------------------------------------------------------------

    /** The Recipes button: the user's recipes, New recipe, Cookware. */
    public Screen list(UserProfile profile, Locale locale, String intro) {
        List<RecipeRepository.Listed> listed = recipes.recipes(profile.userId());
        StringBuilder text = new StringBuilder();
        if (intro != null) {
            text.append(intro).append("\n\n");
        }
        text.append(t.msg(listed.isEmpty() ? MessageKey.RECIPES_EMPTY : MessageKey.RECIPES_TITLE, locale));
        Screen.Rows rows = new Screen.Rows();
        for (RecipeRepository.Listed l : listed) {
            rows.row(Screen.button(listLabel(l.latest(), profile.displayUnit(), locale),
                    CallbackData.of(FEATURE, CARD, l.recipe().id())));
        }
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_NEW, locale), CallbackData.of(FEATURE, NEW)),
                Screen.button(t.msg(MessageKey.RECIPE_BUTTON_COOKWARE, locale),
                        CallbackData.of(CookwareBotService.FEATURE, CookwareBotService.LIST)));
        return new Screen(text.toString(), rows.build());
    }

    private String listLabel(RecipeVersion v, DisplayUnit unit, Locale locale) {
        String name = DiaryTexts.shorten(v.recipeName(), DiaryTexts.BUTTON_NAME_MAX);
        if (v.loggable()) {
            return name + " · " + t.kcal(v.per100Cooked().kcal(), locale);
        }
        return name + " · " + t.amount(v.rawTotalGrams(), unit, locale) + " → " + t.amount(v.cookedWeightGrams(), unit, locale);
    }

    /** The card of a recipe's latest ready version. */
    public Screen card(UserProfile profile, Locale locale, long recipeId) {
        Optional<Recipe> recipe = recipes.recipe(profile.userId(), recipeId);
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), recipeId);
        if (recipe.isEmpty() || latest.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeVersion v = latest.get();
        DisplayUnit unit = profile.displayUnit();
        StringBuilder text = new StringBuilder(cardText(v, unit, locale));
        Screen.Rows rows = new Screen.Rows();
        if (recipe.get().archived()) {
            text.append("\n\n").append(t.msg(MessageKey.RECIPE_CARD_ARCHIVED, locale));
            rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RECIPES, locale), CallbackData.of(FEATURE, LIST)));
            return new Screen(text.toString(), rows.build());
        }
        rows.row(v.loggable()
                ? Screen.button(t.msg(MessageKey.RECIPE_BUTTON_LOG, locale), CallbackData.of(FEATURE, LOG, recipeId))
                : Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RAW_COOKED, locale), CallbackData.of(FEATURE, PORTION_RAW, recipeId)),
                Screen.button(t.msg(MessageKey.RECIPE_BUTTON_COOK_AGAIN, locale), CallbackData.of(FEATURE, COOK_AGAIN, recipeId)));
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_EDIT, locale), CallbackData.of(FEATURE, EDIT, recipeId)),
                Screen.button(t.msg(MessageKey.RECIPE_BUTTON_ARCHIVE, locale), CallbackData.of(FEATURE, ARCHIVE, recipeId)));
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RECIPES, locale), CallbackData.of(FEATURE, LIST)));
        return new Screen(text.toString(), rows.build());
    }

    String cardText(RecipeVersion v, DisplayUnit unit, Locale locale) {
        StringBuilder text = new StringBuilder(t.msg(MessageKey.RECIPE_CARD_TITLE, locale, v.recipeName(), v.versionNo()));
        if (v.loggable()) {
            Nutrients p = v.per100Cooked();
            Nutrients total = v.totals();
            text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_PER100, locale,
                    t.nutrients(p.kcal(), p.protein(), p.fat(), p.carbs(), locale)));
            if (unit == DisplayUnit.OZ) {
                Nutrients oz = p.forGrams(Units.ouncesToGrams(1));
                text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_PER_OZ, locale,
                        t.nutrients(oz.kcal(), oz.protein(), oz.fat(), oz.carbs(), locale)));
            }
            text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_YIELD, locale,
                    t.amount(v.cookedWeightGrams(), unit, locale), t.amount(v.rawTotalGrams(), unit, locale)));
            text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_TOTAL, locale,
                    t.nutrients(total.kcal(), total.protein(), total.fat(), total.carbs(), locale)));
            List<RecipeIngredient> ingredients = recipes.ingredients(v.id());
            if (!ingredients.isEmpty()) {
                text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_INGREDIENTS, locale, ingredientSummary(ingredients, unit, locale)));
            }
            text.append("\n\n").append(t.msg(MessageKey.RECIPE_CARD_NOTE, locale));
        } else {
            text.append('\n').append(t.msg(MessageKey.RECIPE_CARD_YIELD, locale,
                    t.amount(v.cookedWeightGrams(), unit, locale), t.amount(v.rawTotalGrams(), unit, locale)));
            text.append("\n\n").append(t.msg(MessageKey.RECIPE_CARD_WEIGHT_ONLY, locale));
        }
        return text.toString();
    }

    private String ingredientSummary(List<RecipeIngredient> ingredients, DisplayUnit unit, Locale locale) {
        List<String> parts = new ArrayList<>();
        for (RecipeIngredient i : ingredients) {
            parts.add(i.foodName() + " " + t.amount(i.grams(), unit, locale));
        }
        return String.join("; ", parts);
    }

    // --- logging portions ----------------------------------------------------------------------------

    /** Log portion: parts of the pot (one tap) or grams typed as cooked / raw-equivalent. */
    public Screen logMenu(UserProfile profile, Locale locale, long recipeId) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), recipeId).filter(RecipeVersion::loggable);
        if (latest.isEmpty()) {
            return card(profile, locale, recipeId);
        }
        RecipeVersion v = latest.get();
        Meal meal = profile.defaultMeal(diary.clock());
        List<InlineKeyboardButton> parts = new ArrayList<>();
        for (Fraction f : Fraction.values()) {
            parts.add(Screen.button(f.label, CallbackData.of(FEATURE, FRACTION, recipeId + "_" + f.code + meal.code())));
        }
        Screen.Rows rows = new Screen.Rows().row(parts)
                .row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_COOKED_GRAMS, locale), CallbackData.of(FEATURE, PORTION_COOKED, recipeId)),
                        Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RAW_GRAMS, locale), CallbackData.of(FEATURE, PORTION_RAW, recipeId)))
                .row(Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, CARD, recipeId)));
        return new Screen(t.msg(MessageKey.RECIPE_LOG_TITLE, locale, v.recipeName(),
                t.amount(v.cookedWeightGrams(), profile.displayUnit(), locale), t.meal(meal, locale)), rows.build());
    }

    /** A part of the pot, logged in one tap. */
    public Screen logFraction(UserProfile profile, Locale locale, long recipeId, String code) {
        if (code == null || code.length() != 2) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        Optional<Fraction> fraction = Fraction.fromCode(code.substring(0, 1));
        Optional<Meal> meal = Meal.fromCode(code.substring(1));
        Optional<RecipeVersion> v = recipes.latest(profile.userId(), recipeId).filter(RecipeVersion::loggable);
        if (fraction.isEmpty() || meal.isEmpty() || v.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        return logged(profile, locale, RecipeService.fraction(v.get(), fraction.get().value), meal.get());
    }

    /** Grams typed after "Cooked grams…" / "Raw-equivalent grams…" (or raw grams of a weight-only dish). */
    public Screen logTyped(UserProfile profile, Locale locale, long recipeId, double grams, boolean raw) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), recipeId);
        if (latest.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeVersion v = latest.get();
        if (!v.loggable()) {
            return rawAnswer(profile, locale, v, grams);
        }
        RecipeService.Portion portion = raw ? RecipeService.raw(v, grams) : RecipeService.cooked(v, grams);
        return logged(profile, locale, portion, profile.defaultMeal(diary.clock()));
    }

    /** The original bot's answer: R g raw → R × cooked / raw g of the cooked dish. */
    Screen rawAnswer(UserProfile profile, Locale locale, RecipeVersion v, double rawGrams) {
        String text = rawLine(profile, locale, RecipeService.raw(v, rawGrams));
        Screen.Rows rows = new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_RAW_COOKED, locale), CallbackData.of(FEATURE, PORTION_RAW, v.recipeId())),
                        Screen.button(t.msg(MessageKey.RECIPE_BUTTON_EDIT, locale), CallbackData.of(FEATURE, EDIT, v.recipeId())));
        return new Screen(text + "\n\n" + t.msg(MessageKey.RECIPE_CARD_WEIGHT_ONLY, locale), rows.build());
    }

    private String rawLine(UserProfile profile, Locale locale, RecipeService.Portion portion) {
        DisplayUnit unit = profile.displayUnit();
        return t.msg(MessageKey.RECIPE_RAW_ANSWER, locale, t.amount(portion.rawGrams(), unit, locale),
                t.amount(portion.cookedGrams(), unit, locale), portion.version().recipeName());
    }

    private Screen logged(UserProfile profile, Locale locale, RecipeService.Portion portion, Meal meal) {
        DiaryService.Logged logged = recipes.log(profile.userId(), portion, meal);
        Screen confirmation = diaryScreens.confirmation(profile, locale, logged);
        if (portion.rawGrams() == null) {
            return confirmation;
        }
        return new Screen(confirmation.text() + "\n" + rawLine(profile, locale, portion), confirmation.rows());
    }

    /**
     * A recipe chosen in free-text logging: the draft card when an amount was typed (raw-equivalent
     * when the text says raw/dry), otherwise the Log portion menu.
     */
    public Screen fromSearch(UserProfile profile, Locale locale, long recipeId, Double amount, AmountUnit unit,
                             PrepState desiredState) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), recipeId);
        if (latest.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeVersion v = latest.get();
        Double grams = switch (unit) {
            case GRAM, ML -> amount;
            case OUNCE -> amount == null ? null : Units.ouncesToGrams(amount);
            case FLUID_OUNCE -> amount == null ? null : Units.fluidOuncesToMl(amount);
            case COUNT, NONE -> null;
        };
        boolean raw = desiredState != null && desiredState.uncooked();
        if (!v.loggable()) {
            return grams != null && raw ? rawAnswer(profile, locale, v, grams) : card(profile, locale, recipeId);
        }
        if (grams == null || grams <= 0) {
            return logMenu(profile, locale, recipeId);
        }
        Meal meal = profile.defaultMeal(diary.clock());
        RecipeDraft draft = raw
                ? new RecipeDraft(recipeId, RecipeService.raw(v, grams).cookedGrams(), meal, grams)
                : new RecipeDraft(recipeId, grams, meal, null);
        return draft(profile, locale, draft);
    }

    /** Draft card of a recipe portion: ✅ Log, ±, meal. */
    public Screen draft(UserProfile profile, Locale locale, RecipeDraft draft) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), draft.recipeId()).filter(RecipeVersion::loggable);
        if (latest.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeVersion v = latest.get();
        DisplayUnit unit = profile.displayUnit();
        Nutrients n = RecipeMath.portion(v.totals(), draft.cookedGrams(), v.cookedWeightGrams());
        StringBuilder text = new StringBuilder(v.recipeName()).append(" · ").append(t.msg(MessageKey.FOOD_TAG_COOKED, locale))
                .append('\n').append(t.amount(draft.cookedGrams(), unit, locale)).append(" · ").append(t.meal(draft.meal(), locale))
                .append('\n').append(t.nutrients(n.kcal(), n.protein(), n.fat(), n.carbs(), locale));
        if (draft.rawGrams() != null) {
            text.append('\n').append(rawLine(profile, locale, new RecipeService.Portion(v, draft.cookedGrams(), draft.rawGrams())));
        }
        Screen.Rows rows = new Screen.Rows()
                .row(Screen.button(t.msg(MessageKey.LOG_BUTTON_LOG, locale), CallbackData.of(FEATURE, CONFIRM, draft.encode())));
        List<InlineKeyboardButton> deltas = new ArrayList<>();
        for (double delta : DiaryBotService.deltas(unit)) {
            double grams = draft.cookedGrams() + Units.toGrams(delta, unit);
            deltas.add(Screen.button(t.delta(delta, unit, locale), CallbackData.of(FEATURE, DRAFT, draft.withGrams(grams).encode())));
        }
        rows.row(deltas);
        rows.row(diaryScreens.mealButtons(locale, draft.meal(), m -> CallbackData.of(FEATURE, DRAFT, draft.withMeal(m).encode())));
        return new Screen(text.toString(), rows.build());
    }

    public Screen confirm(UserProfile profile, Locale locale, RecipeDraft draft) {
        Optional<RecipeVersion> latest = recipes.latest(profile.userId(), draft.recipeId()).filter(RecipeVersion::loggable);
        if (latest.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeService.Portion portion = new RecipeService.Portion(latest.get(), draft.cookedGrams(), draft.rawGrams());
        return logged(profile, locale, portion, draft.meal());
    }

    // --- building a version: ingredients -------------------------------------------------------------

    /** The ingredient list of the version being built, with Done / amounts / cancel. */
    public Screen ingredients(UserProfile profile, Locale locale, RecipeVersion v, String note) {
        DisplayUnit unit = profile.displayUnit();
        List<RecipeIngredient> ingredients = recipes.ingredients(v.id());
        StringBuilder text = new StringBuilder();
        if (note != null) {
            text.append(note).append("\n\n");
        }
        text.append(t.msg(MessageKey.RECIPE_INGREDIENTS_TITLE, locale, v.recipeName(), ingredients.size()));
        for (RecipeIngredient i : ingredients) {
            Nutrients n = i.per100().forGrams(i.grams());
            text.append("\n• ").append(i.foodName()).append(" — ").append(t.amount(i.grams(), unit, locale))
                    .append(" · ").append(t.kcal(n.kcal(), locale));
        }
        text.append("\n\n").append(t.msg(MessageKey.RECIPE_INGREDIENTS_HINT, locale));
        Screen.Rows rows = new Screen.Rows();
        for (RecipeIngredient i : ingredients) {
            rows.row(Screen.button("✏️ " + DiaryTexts.shorten(i.foodName(), DiaryTexts.BUTTON_NAME_MAX) + " · "
                    + t.amount(i.grams(), unit, locale), CallbackData.of(FEATURE, INGREDIENT, i.id())));
        }
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_DONE, locale), CallbackData.of(FEATURE, DONE)),
                Screen.button(t.msg(MessageKey.RECIPE_BUTTON_CANCEL, locale), CallbackData.of(FEATURE, CANCEL)));
        return new Screen(text.toString(), rows.build());
    }

    /** An ingredient typed in the ingredient step ("buckwheat 200 g"). Raw/dry is preferred when the text does not say. */
    public Screen ingredientFromText(UserProfile profile, Locale locale, RecipeVersion v, String text) {
        Optional<ParsedInput> parsed = DiaryInputParser.parse(text);
        if (parsed.isEmpty() || !(parsed.get() instanceof ParsedInput.FoodRequest request)) {
            throw mistake(t.msg(MessageKey.RECIPE_INGREDIENT_NOT_UNDERSTOOD, locale));
        }
        SearchQuery query = SearchQuery.parse(request.query());
        if (query.isEmpty()) {
            throw mistake(t.msg(MessageKey.RECIPE_INGREDIENT_NOT_UNDERSTOOD, locale));
        }
        boolean stateGiven = query.desiredState() != null;
        SearchQuery preferRaw = stateGiven ? query
                : new SearchQuery(query.text(), query.tokens(), query.head(), PrepState.RAW, "raw", query.packaged());
        List<FoodHit> hits = search.referenceFoods(preferRaw, RESULT_LIMIT);
        if (hits.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_INGREDIENT_NOT_FOUND, locale, request.query()));
        }
        Optional<FoodHit> confident = FoodMatchPicker.pick(hits, preferRaw.desiredState());
        if (confident.isEmpty() && !stateGiven) {
            // "гречка" → dry, cooked and an unspecified variant match equally: the one raw/dry food wins.
            int best = hits.stream().mapToInt(FoodHit::match).max().orElse(0);
            List<FoodHit> uncooked = hits.stream()
                    .filter(h -> h.match() == best && h.food().state().uncooked()).toList();
            confident = uncooked.size() == 1 ? Optional.of(uncooked.get(0)) : Optional.empty();
        }
        if (confident.isPresent()) {
            long foodId = confident.get().food().id();
            if (!stateGiven && confident.get().food().state() == PrepState.COOKED) {
                foodId = rawCooked.variants(foodId).map(RawCookedService.Variants::rawFoodId).orElse(foodId);
            }
            Double grams = grams(foodId, request.amount(), request.unit());
            if (grams == null) {
                throw mistake(t.msg(MessageKey.RECIPE_INGREDIENT_NO_AMOUNT, locale, request.query(), request.query()));
            }
            return added(profile, locale, foodId, grams);
        }
        Screen.Rows rows = new Screen.Rows();
        for (FoodHit hit : hits) {
            Double grams = grams(hit.food().id(), request.amount(), request.unit());
            if (grams == null) {
                throw mistake(t.msg(MessageKey.RECIPE_INGREDIENT_NO_AMOUNT, locale, request.query(), request.query()));
            }
            rows.row(Screen.button(foodBot.buttonText(toResult(hit.food()), locale),
                    CallbackData.of(FEATURE, INGREDIENT_PICK, hit.food().id() + "_" + DiaryTexts.number(grams, 1))));
        }
        return new Screen(t.msg(MessageKey.LOG_CHOOSE, locale, request.query()), rows.build());
    }

    /** Adds an ingredient to the version being built; the ingredient list with an "added" note. */
    public Screen added(UserProfile profile, Locale locale, long foodId, double grams) {
        Optional<RecipeIngredient> added = recipes.addIngredient(profile.userId(), foodId, grams);
        Optional<RecipeVersion> v = recipes.current(profile.userId());
        if (added.isEmpty() || v.isEmpty()) {
            return Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale));
        }
        RecipeIngredient i = added.get();
        String tag = foodBot.stateTag(i.state(), FoodSource.USER, locale);
        String note = t.msg(MessageKey.RECIPE_ADDED, locale, i.foodName() + (tag == null ? "" : " · " + tag),
                t.amount(i.grams(), profile.displayUnit(), locale));
        Screen screen = ingredients(profile, locale, v.get(), note);
        if (!recipes.canSwitchState(i.foodId())) {
            return screen;
        }
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        rows.add(List.of(Screen.button(t.msg(i.state() == PrepState.COOKED ? MessageKey.RECIPE_BUTTON_SWITCH_RAW
                : MessageKey.RECIPE_BUTTON_SWITCH_COOKED, locale), CallbackData.of(FEATURE, INGREDIENT_SWITCH, i.id()))));
        rows.addAll(screen.rows());
        return new Screen(screen.text(), List.copyOf(rows));
    }

    /** Editor of one ingredient: amount ±, raw/cooked, remove. */
    public Screen ingredientEditor(UserProfile profile, Locale locale, RecipeIngredient i) {
        DisplayUnit unit = profile.displayUnit();
        Nutrients n = i.per100().forGrams(i.grams());
        String tag = foodBot.stateTag(i.state(), FoodSource.USER, locale);
        String text = i.foodName() + (tag == null ? "" : " · " + tag) + "\n" + t.amount(i.grams(), unit, locale) + "\n"
                + t.nutrients(n.kcal(), n.protein(), n.fat(), n.carbs(), locale);
        Screen.Rows rows = new Screen.Rows();
        List<InlineKeyboardButton> deltas = new ArrayList<>();
        for (double delta : DiaryBotService.deltas(unit)) {
            deltas.add(Screen.button(t.delta(delta, unit, locale), CallbackData.of(FEATURE, INGREDIENT_ADJUST,
                    i.id() + "_" + DiaryTexts.number(Units.toGrams(delta, unit), 1))));
        }
        rows.row(deltas);
        if (recipes.canSwitchState(i.foodId())) {
            rows.row(Screen.button(t.msg(i.state() == PrepState.COOKED ? MessageKey.RECIPE_BUTTON_SWITCH_RAW
                    : MessageKey.RECIPE_BUTTON_SWITCH_COOKED, locale), CallbackData.of(FEATURE, INGREDIENT_SWITCH, i.id())));
        }
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_REMOVE, locale), CallbackData.of(FEATURE, INGREDIENT_REMOVE, i.id())),
                Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, INGREDIENTS)));
        return new Screen(text, rows.build());
    }

    private Double grams(long foodId, Double amount, AmountUnit unit) {
        if (amount == null) {
            return null;
        }
        return switch (unit) {
            case GRAM, ML -> amount;
            case OUNCE -> Units.ouncesToGrams(amount);
            case FLUID_OUNCE -> Units.fluidOuncesToMl(amount);
            case COUNT -> foods.defaultPortion(foodId).map(p -> p.gramWeight() * amount).orElse(amount);
            case NONE -> null;
        };
    }

    private static FoodSearchResult toResult(FoodItem food) {
        return new FoodSearchResult(FoodSearchResult.Type.REFERENCE_FOOD,
                food.id(), food.name(), food.brand(), food.state(), food.per100().kcal(), food.basisUnit(), food.source());
    }

    // --- building a version: weighing ----------------------------------------------------------------

    /** Raw weight of a dish without ingredients (weight-only). */
    public Screen rawWeightPrompt(UserProfile profile, Locale locale, RecipeVersion v) {
        return new Screen(t.msg(MessageKey.RECIPE_RAW_WEIGHT_ASK, locale, v.recipeName(), example(profile.displayUnit(), 200, locale)),
                new Screen.Rows().row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_CANCEL, locale), CallbackData.of(FEATURE, CANCEL))).build());
    }

    /**
     * Weighing: the cooked weight is sent as text, gross in the chosen cookware (its tare is subtracted)
     * or net without one; buttons choose another cookware, add one, reuse last time's weight.
     */
    public Screen weighing(UserProfile profile, Locale locale, RecipeVersion v, String header) {
        long userId = profile.userId();
        DisplayUnit unit = profile.displayUnit();
        Optional<Cookware> chosen = recipes.currentCookware(userId).flatMap(id -> recipes.cookware(userId, id));
        StringBuilder text = new StringBuilder();
        if (header != null) {
            text.append(header).append("\n\n");
        }
        text.append(chosen.isPresent()
                ? t.msg(MessageKey.RECIPE_WEIGHT_ASK_GROSS, locale, v.recipeName(), chosen.get().name(),
                t.amount(chosen.get().tareGrams(), unit, locale), example(unit, chosen.get().tareGrams() + 1000, locale))
                : t.msg(MessageKey.RECIPE_WEIGHT_ASK_NET, locale, v.recipeName(), example(unit, 1000, locale)));
        Screen.Rows rows = new Screen.Rows();
        for (Cookware c : recipes.cookware(userId)) {
            if (chosen.isEmpty() || chosen.get().id() != c.id()) {
                rows.row(Screen.button("🍳 " + DiaryTexts.shorten(c.name(), DiaryTexts.BUTTON_NAME_MAX) + " ("
                        + t.amount(c.tareGrams(), unit, locale) + ")", CallbackData.of(FEATURE, POT, c.id())));
            }
        }
        if (chosen.isPresent()) {
            rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_NO_POT, locale), CallbackData.of(FEATURE, POT, 0)));
        }
        rows.row(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_NEW_POT, locale), CallbackData.of(FEATURE, NEW_POT)));
        recipes.latest(userId, v.recipeId()).ifPresent(previous -> rows.row(Screen.button(
                t.msg(MessageKey.RECIPE_BUTTON_SAME_WEIGHT, locale, t.amount(previous.cookedWeightGrams(), unit, locale)),
                CallbackData.of(FEATURE, SAME_WEIGHT, v.id()))));
        List<InlineKeyboardButton> last = new ArrayList<>();
        if (!v.weightOnly() && !recipes.ingredients(v.id()).isEmpty()) {
            last.add(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_AMOUNTS, locale), CallbackData.of(FEATURE, INGREDIENTS)));
        }
        last.add(Screen.button(t.msg(MessageKey.RECIPE_BUTTON_CANCEL, locale), CallbackData.of(FEATURE, CANCEL)));
        rows.row(last);
        return new Screen(text.toString(), rows.build());
    }

    /** Cook again: the last ingredients and the weighing prompt in one message. */
    public Screen cookAgain(UserProfile profile, Locale locale, RecipeVersion v) {
        List<RecipeIngredient> ingredients = recipes.ingredients(v.id());
        String header = t.msg(MessageKey.RECIPE_COOK_AGAIN, locale, v.recipeName(), v.versionNo());
        if (!ingredients.isEmpty()) {
            header += "\n" + t.msg(MessageKey.RECIPE_CARD_INGREDIENTS, locale,
                    ingredientSummary(ingredients, profile.displayUnit(), locale));
        }
        return weighing(profile, locale, v, header);
    }

    /** The weight on the scale: the version becomes ready; its card. */
    public Screen finishCooking(UserProfile profile, Locale locale, double grams, boolean net) {
        long userId = profile.userId();
        Optional<Cookware> chosen = net ? Optional.empty()
                : recipes.currentCookware(userId).flatMap(id -> recipes.cookware(userId, id));
        if (chosen.isPresent() && grams <= chosen.get().tareGrams()) {
            throw mistake(t.msg(MessageKey.RECIPE_WEIGHT_TOO_SMALL, locale, chosen.get().name(),
                    t.amount(chosen.get().tareGrams(), profile.displayUnit(), locale)));
        }
        return recipes.finishCooking(userId, grams, net)
                .map(v -> card(profile, locale, v.recipeId()))
                .orElseGet(() -> Screen.text(t.msg(MessageKey.RECIPE_NOT_AVAILABLE, locale)));
    }

    private String example(DisplayUnit unit, double grams, Locale locale) {
        return unit == DisplayUnit.OZ
                ? DiaryTexts.number(Units.gramsToOunces(grams), 1) + " " + t.msg(MessageKey.UNIT_OZ, locale)
                : DiaryTexts.number(grams, 0) + " " + t.msg(MessageKey.FOOD_UNIT_G, locale);
    }

    static WrongInputException mistake(String text) {
        return new WrongInputException(text.replace("%", "%%"));
    }
}
