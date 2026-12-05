package com.nutritrack.bot.yields.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.FoodMatchPicker;
import com.nutritrack.bot.diary.bot.DiaryBotService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.NewEntry;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.rawcooked.UserYieldRepository;
import com.nutritrack.bot.food.rawcooked.YieldConversionService;
import com.nutritrack.bot.food.rawcooked.YieldConversionService.Conversion;
import com.nutritrack.bot.food.rawcooked.YieldConversionService.Target;
import com.nutritrack.bot.food.rawcooked.YieldFactor;
import com.nutritrack.bot.food.rawcooked.YieldFactors;
import com.nutritrack.bot.food.rawcooked.YieldMath;
import com.nutritrack.bot.food.search.FoodHit;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.food.search.SearchQuery;
import com.nutritrack.bot.yields.YieldRequest;
import com.nutritrack.bot.yields.YieldTextParser;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Raw ↔ cooked conversion of single foods (prompt 07), callback feature {@code yld}:
 * {@code yld:conv:<foodId>} (food card button), {@code yld:log:<rawFoodId>_<rawGrams>} (log the cooked food by
 * its raw weight), {@code yld:set:<rawFoodId>} (type my factor), {@code yld:weigh:<rawFoodId>} (single-ingredient
 * recipe to measure the factor). Every answer says which factor it used.
 */
@Service
public class YieldBotService {

    public static final String FEATURE = "yld";
    public static final String CONVERT = "conv";
    public static final String LOG = "log";
    public static final String SET = "set";
    public static final String WEIGH = "weigh";

    static final int SEARCH_LIMIT = 8;
    /** The amounts the card converts. */
    static final double CARD_GRAMS = 100;

    private final YieldConversionService conversions;
    private final UserYieldRepository yields;
    private final FoodSearchService search;
    private final UserProfileService profiles;
    private final DiaryService diary;
    private final DiaryBotService diaryScreens;
    private final DiaryTexts t;

    public YieldBotService(YieldConversionService conversions, UserYieldRepository yields, FoodSearchService search,
                           UserProfileService profiles, DiaryService diary, DiaryBotService diaryScreens, DiaryTexts t) {
        this.conversions = conversions;
        this.yields = yields;
        this.search = search;
        this.profiles = profiles;
        this.diary = diary;
        this.diaryScreens = diaryScreens;
        this.t = t;
    }

    // --- free text -----------------------------------------------------------------------------------

    /** "70 g dry rice → cooked" or "my rice ×2.8"; empty when the text is not such a request. */
    public Optional<Screen> fromText(long userId, Locale locale, String text) {
        Optional<YieldRequest> parsed = YieldTextParser.parse(text);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        UserProfile profile = profiles.getOrCreate(userId);
        return Optional.of(switch (parsed.get()) {
            case YieldRequest.Convert convert -> convert(profile, locale, convert);
            case YieldRequest.SetFactor set -> setFactor(profile, locale, set);
        });
    }

    private Screen convert(UserProfile profile, Locale locale, YieldRequest.Convert request) {
        Optional<Target> target = resolve(profile.userId(), request.query());
        if (target.isEmpty()) {
            return Screen.text(t.msg(MessageKey.YIELD_NOT_FOUND, locale, request.query()));
        }
        boolean ounces = request.ounces() == null ? profile.displayUnit() == DisplayUnit.OZ : request.ounces();
        double grams = ounces ? Units.ouncesToGrams(request.amount()) : request.amount();
        Optional<Conversion> conversion = conversions.convert(profile.userId(), target.get(), grams, request.from());
        return conversion.map(c -> answer(profile, locale, c)).orElseGet(() -> unknown(locale, target.get()));
    }

    private Screen setFactor(UserProfile profile, Locale locale, YieldRequest.SetFactor request) {
        Optional<Target> target = resolve(profile.userId(), request.query());
        if (target.isEmpty()) {
            return Screen.text(t.msg(MessageKey.YIELD_NOT_FOUND, locale, request.query()));
        }
        return saveFactor(profile, locale, target.get(), request.factor());
    }

    /** Saves a typed factor and shows the food's conversion with it; asks again for an implausible factor. */
    public Screen saveFactor(UserProfile profile, Locale locale, Target target, double factor) {
        if (!YieldFactors.plausible(factor)) {
            return Screen.text(t.msg(MessageKey.YIELD_FACTOR_INVALID, locale, DiaryTexts.number(YieldMath.MIN_YIELD, 1),
                    DiaryTexts.number(YieldMath.MAX_YIELD, 1)));
        }
        conversions.saveManual(profile.userId(), target, factor);
        Screen card = card(profile, locale, target);
        return new Screen(t.msg(MessageKey.YIELD_FACTOR_SAVED, locale, shortName(target.raw()),
                DiaryTexts.number(factor, 2)) + "\n\n" + card.text(), card.rows());
    }

    /**
     * The food a conversion request means: the confident match first, then the other hits; a food with a
     * raw/cooked pair or a factor of the user wins over one without (which can only be weighed).
     */
    Optional<Target> resolve(long userId, String query) {
        SearchQuery q = SearchQuery.parse(query);
        if (q.isEmpty()) {
            return Optional.empty();
        }
        List<FoodHit> hits = search.referenceFoods(q, SEARCH_LIMIT);
        Set<Long> ids = new LinkedHashSet<>();
        FoodMatchPicker.pick(hits, q.desiredState()).ifPresent(h -> ids.add(h.food().id()));
        hits.forEach(h -> ids.add(h.food().id()));
        Target fallback = null;
        for (long id : ids) {
            Optional<Target> target = conversions.target(id);
            if (target.isEmpty()) {
                continue;
            }
            if (target.get().cooked() != null || yields.hasAny(userId, target.get().rawFoodId())) {
                return target;
            }
            fallback = fallback == null ? target.get() : fallback;
        }
        return Optional.ofNullable(fallback);
    }

    // --- screens -------------------------------------------------------------------------------------

    /** Food card button: 100 g each way, the factor, how to convert any amount. */
    public Screen convertCard(long userId, Locale locale, long foodId) {
        UserProfile profile = profiles.getOrCreate(userId);
        return conversions.target(foodId)
                .map(target -> card(profile, locale, target))
                .orElseGet(() -> Screen.text(t.msg(MessageKey.YIELD_NOT_FOUND, locale, foodName(foodId))));
    }

    Screen card(UserProfile profile, Locale locale, Target target) {
        Optional<YieldFactor> factor = conversions.factor(profile.userId(), target);
        if (factor.isEmpty()) {
            return unknown(locale, target);
        }
        DisplayUnit unit = profile.displayUnit();
        double base = unit == DisplayUnit.OZ ? Units.ouncesToGrams(4) : CARD_GRAMS;
        Conversion fromRaw = YieldConversionService.convert(target, factor.get(), base, PrepState.RAW);
        Conversion fromCooked = YieldConversionService.convert(target, factor.get(), base, PrepState.COOKED);
        String name = shortName(target.raw());
        String text = t.msg(MessageKey.YIELD_CARD_TITLE, locale, target.raw().name())
                + "\n" + line(profile, locale, fromRaw) + "\n" + line(profile, locale, fromCooked)
                + "\n" + factorLine(profile, locale, target, factor.get())
                + "\n\n" + t.msg(MessageKey.YIELD_CARD_HINT, locale, name, uncookedWord(target, locale));
        return new Screen(text, factorButtons(locale, target, factor.get()).build());
    }

    /** The answer to "70 g dry rice → cooked": amounts, energy, factor; Log and factor buttons. */
    Screen answer(UserProfile profile, Locale locale, Conversion c) {
        Target target = c.target();
        Nutrients n = c.total();
        String text = t.msg(MessageKey.YIELD_CARD_TITLE, locale, target.raw().name())
                + "\n" + line(profile, locale, c)
                + "\n" + t.nutrients(profile.lite(), n.kcal(), n.protein(), n.fat(), n.carbs(), locale)
                + "\n" + factorLine(profile, locale, target, c.factor());
        Screen.Rows rows = new Screen.Rows();
        String logged = target.cooked() != null
                ? t.amount(c.cookedGrams(), profile.displayUnit(), locale) + " " + t.msg(MessageKey.FOOD_TAG_COOKED, locale)
                : t.amount(c.rawGrams(), profile.displayUnit(), locale) + " " + uncookedWord(target, locale);
        rows.row(Screen.button(t.msg(MessageKey.YIELD_BUTTON_LOG, locale, logged),
                CallbackData.of(FEATURE, LOG, target.rawFoodId() + "_" + DiaryTexts.number(c.rawGrams(), 1))));
        Screen.Rows more = factorButtons(locale, target, c.factor());
        more.build().forEach(rows::row);
        return new Screen(text, rows.build());
    }

    /** No factor at all: weigh once (or type a factor). */
    Screen unknown(Locale locale, Target target) {
        Screen.Rows rows = new Screen.Rows().row(
                Screen.button(t.msg(MessageKey.YIELD_BUTTON_WEIGH, locale), CallbackData.of(FEATURE, WEIGH, target.rawFoodId())),
                Screen.button(t.msg(MessageKey.YIELD_BUTTON_SET, locale), CallbackData.of(FEATURE, SET, target.rawFoodId())));
        return new Screen(t.msg(MessageKey.YIELD_UNKNOWN, locale, target.raw().name()), rows.build());
    }

    private Screen.Rows factorButtons(Locale locale, Target target, YieldFactor factor) {
        Screen.Rows rows = new Screen.Rows();
        if (factor.source() == YieldFactor.Source.MEASURED) {
            rows.row(Screen.button(t.msg(MessageKey.YIELD_BUTTON_SET, locale), CallbackData.of(FEATURE, SET, target.rawFoodId())));
        } else {
            // Not measured yet: weighing once gives the user's own factor, which then wins.
            rows.row(Screen.button(t.msg(MessageKey.YIELD_BUTTON_WEIGH, locale), CallbackData.of(FEATURE, WEIGH, target.rawFoodId())),
                    Screen.button(t.msg(MessageKey.YIELD_BUTTON_SET, locale), CallbackData.of(FEATURE, SET, target.rawFoodId())));
        }
        return rows;
    }

    /** "70 g dry → 196 g cooked" (from what was given to what it is). */
    private String line(UserProfile profile, Locale locale, Conversion c) {
        DisplayUnit unit = profile.displayUnit();
        String raw = t.amount(c.rawGrams(), unit, locale) + " " + uncookedWord(c.target(), locale);
        String cooked = t.amount(c.cookedGrams(), unit, locale) + " " + t.msg(MessageKey.FOOD_TAG_COOKED, locale);
        return c.fromCooked() ? cooked + " → " + raw : raw + " → " + cooked;
    }

    /** "Factor: your buckwheat groats, measured Dec 2: ×2.8". */
    public String factorLine(UserProfile profile, Locale locale, Target target, YieldFactor factor) {
        String value = DiaryTexts.number(factor.factor(), 2);
        String name = shortName(target.raw());
        String described = switch (factor.source()) {
            case MEASURED -> factor.measurements() > 1
                    ? t.msg(MessageKey.YIELD_FACTOR_MEASURED_MEDIAN, locale, name, factor.measurements(),
                    date(profile, locale, factor.at()), value)
                    : t.msg(MessageKey.YIELD_FACTOR_MEASURED, locale, name, date(profile, locale, factor.at()), value);
            case MANUAL -> t.msg(MessageKey.YIELD_FACTOR_MANUAL, locale, name, date(profile, locale, factor.at()), value);
            case REFERENCE -> t.msg(MessageKey.YIELD_FACTOR_REFERENCE, locale, value);
        };
        return t.msg(MessageKey.YIELD_FACTOR_LINE, locale, described);
    }

    // --- logging -------------------------------------------------------------------------------------

    /**
     * Logs {@code rawGrams} of the target: as the cooked food with the converted cooked grams when there is
     * one (energy from the raw amount), else as the raw food; the description records the factor.
     */
    public Screen log(long userId, Locale locale, long rawFoodId, double rawGrams) {
        UserProfile profile = profiles.getOrCreate(userId);
        Optional<Target> target = conversions.target(rawFoodId);
        Optional<Conversion> conversion = target.flatMap(tg -> conversions.convert(userId, tg, rawGrams, PrepState.RAW));
        if (conversion.isEmpty() || rawGrams <= 0) {
            return Screen.text(t.msg(MessageKey.LOG_EXPIRED, locale));
        }
        Conversion c = conversion.get();
        Meal meal = profile.defaultMeal(diary.clock());
        DiaryService.Logged logged = diary.logEntry(userId, entry(profile, locale, c, meal));
        return diaryScreens.confirmation(profile, locale, logged);
    }

    NewEntry entry(UserProfile profile, Locale locale, Conversion c, Meal meal) {
        Target target = c.target();
        String factor = DiaryTexts.number(c.factor().factor(), 2);
        String source = t.msg(switch (c.factor().source()) {
            case MEASURED -> MessageKey.YIELD_SHORT_MEASURED;
            case MANUAL -> MessageKey.YIELD_SHORT_MANUAL;
            case REFERENCE -> MessageKey.YIELD_SHORT_REFERENCE;
        }, locale);
        DisplayUnit unit = profile.displayUnit();
        if (target.cooked() != null) {
            FoodItem cooked = target.cooked();
            String description = t.msg(MessageKey.YIELD_ENTRY_FROM_RAW, locale, cooked.name(),
                    t.amount(c.rawGrams(), unit, locale), uncookedWord(target, locale), factor, source);
            return new NewEntry(meal, cooked.id(), null, null, description, round1(c.cookedGrams()), c.total(),
                    cooked.source().dbValue());
        }
        FoodItem raw = target.raw();
        String description = t.msg(MessageKey.YIELD_ENTRY_WITH_COOKED, locale, raw.name(),
                t.amount(c.cookedGrams(), unit, locale), factor, source);
        return new NewEntry(meal, raw.id(), null, null, description, round1(c.rawGrams()), c.total(),
                raw.source().dbValue());
    }

    // --- helpers -------------------------------------------------------------------------------------

    /** "buckwheat groats" of "Buckwheat groats, roasted, dry". */
    public static String shortName(FoodItem food) {
        String name = food.name();
        int comma = name.indexOf(',');
        return (comma > 0 ? name.substring(0, comma) : name).strip().toLowerCase(Locale.ROOT);
    }

    /** "dry" for grains and pasta, else "raw". */
    private String uncookedWord(Target target, Locale locale) {
        return t.msg(target.raw().state() == PrepState.DRY ? MessageKey.FOOD_TAG_DRY : MessageKey.FOOD_TAG_RAW, locale);
    }

    private String date(UserProfile profile, Locale locale, Instant at) {
        return at == null ? "" : DateTimeFormatter.ofPattern(t.msg(MessageKey.YIELD_DATE_PATTERN, locale), locale)
                .format(at.atZone(profile.zone()));
    }

    private String foodName(long foodId) {
        return conversions.foodName(foodId).orElse("?");
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    /** Callback id of {@link #LOG}: raw food id and raw grams. */
    public record LogId(long rawFoodId, double rawGrams) {

        public static Optional<LogId> parse(String id) {
            if (id == null) {
                return Optional.empty();
            }
            String[] parts = id.split("_");
            try {
                return parts.length == 2
                        ? Optional.of(new LogId(Long.parseLong(parts[0]), Double.parseDouble(parts[1])))
                        : Optional.empty();
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
        }
    }
}
