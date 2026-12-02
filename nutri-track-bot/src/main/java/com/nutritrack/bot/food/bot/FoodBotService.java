package com.nutritrack.bot.food.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.BrandedServing;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodPortion;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.OffProduct;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.rawcooked.RawCookedService;
import com.nutritrack.bot.food.search.FoodSearchResult;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Telegram screens of the food database: {@code /food} result list, food card, barcode answer.
 * All numbers come from the database; missing values are shown as "—".
 */
@Service
public class FoodBotService {

    public static final String FEATURE = "food";
    public static final String ACTION_CARD = "card";
    /** Callback of the card's "Log" button, handled by the diary ({@code log:new:<foodId>}). */
    public static final String LOG_FEATURE = "log";
    public static final String LOG_ACTION = "new";
    /** Callback of a recipe in the result list, handled by recipes ({@code rcp:card:<recipeId>}). */
    public static final String RECIPE_FEATURE = "rcp";
    public static final String RECIPE_CARD = "card";
    /** Callback of the card's "Convert raw ↔ cooked" button ({@code yld:conv:<foodId>}). */
    public static final String YIELD_FEATURE = "yld";
    public static final String YIELD_CONVERT = "conv";
    static final int RESULT_LIMIT = 8;
    private static final int BUTTON_NAME_MAX = 44;
    private static final String MISSING = "—";

    private final FoodSearchService search;
    private final FoodRepository foods;
    private final MessageService messages;
    private final RawCookedService rawCooked;

    public FoodBotService(FoodSearchService search, FoodRepository foods,
                          MessageService messages, RawCookedService rawCooked) {
        this.rawCooked = rawCooked;
        this.search = search;
        this.foods = foods;
        this.messages = messages;
    }

    /** {@code /food <query>}: up to 8 results as buttons. */
    public SendMessage searchReply(CustomUpdate update, long userId, String query) {
        Locale locale = update.getLocale();
        if (query == null || query.isBlank()) {
            return text(update, msg(MessageKey.FOOD_USAGE, locale));
        }
        List<FoodSearchResult> results = search.search(userId, query.strip(), locale, RESULT_LIMIT);
        if (results.isEmpty()) {
            return text(update, msg(MessageKey.FOOD_NOT_FOUND, locale, query.strip()));
        }
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        for (FoodSearchResult result : results) {
            InlineKeyboardButton button = new InlineKeyboardButton();
            button.setText(buttonText(result, locale));
            button.setCallbackData((result.type() == FoodSearchResult.Type.USER_RECIPE
                    ? CallbackData.of(RECIPE_FEATURE, RECIPE_CARD, result.id())
                    : CallbackData.of(FEATURE, ACTION_CARD, result.id())).encode());
            rows.add(List.of(button));
        }
        SendMessage message = text(update, msg(MessageKey.FOOD_RESULTS, locale, query.strip()));
        message.setReplyMarkup(new InlineKeyboardMarkup(rows));
        return message;
    }

    /** Full card of a reference food, amounts also in the user's display unit, with a "Log" button. */
    public SendMessage cardReply(CustomUpdate update, long foodId, DisplayUnit unit) {
        Locale locale = update.getLocale();
        return foods.findById(foodId)
                .map(food -> withLogButton(text(update, card(food, null, locale, unit)), food.id(), locale))
                .orElseGet(() -> text(update, msg(MessageKey.FOOD_CARD_NOT_FOUND, locale)));
    }

    private SendMessage withLogButton(SendMessage message, long foodId, Locale locale) {
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText(msg(MessageKey.FOOD_CARD_LOG, locale));
        button.setCallbackData(CallbackData.of(LOG_FEATURE, LOG_ACTION, foodId).encode());
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        rows.add(List.of(button));
        if (rawCooked.variants(foodId).isPresent()) {
            // Raw ↔ cooked conversion with the user's own factor when there is one (prompt 07).
            InlineKeyboardButton convert = new InlineKeyboardButton();
            convert.setText(msg(MessageKey.YIELD_BUTTON_CONVERT, locale));
            convert.setCallbackData(CallbackData.of(YIELD_FEATURE, YIELD_CONVERT, foodId).encode());
            rows.add(List.of(convert));
        }
        message.setReplyMarkup(new InlineKeyboardMarkup(rows));
        return message;
    }

    /** Card text of a food (with its barcode when it was looked up by one). */
    public String card(FoodItem food, String gtin, Locale locale, DisplayUnit unit) {
        List<String> lines = new ArrayList<>();
        lines.add(food.name());
        if (food.brand() != null) {
            lines.add(msg(MessageKey.FOOD_CARD_BRAND, locale, food.brand()));
        }
        String tag = stateTag(food.state(), food.source(), locale);
        if (tag != null) {
            lines.add(msg(MessageKey.FOOD_CARD_STATE, locale, tag));
        }
        lines.add(msg(MessageKey.FOOD_CARD_PER_100, locale, unit(food.basisUnit(), locale),
                nutrients(food.per100(), locale)));
        if (unit == DisplayUnit.OZ && "g".equals(food.basisUnit())) {
            lines.add(perOunceLine(food.per100(), locale));
        }

        Optional<BrandedServing> serving = food.source() == FoodSource.FDC_BRANDED || food.source() == FoodSource.USER
                ? foods.brandedServing(food.id()) : Optional.empty();
        if (serving.isPresent() && serving.get().perServing().kcal() != null) {
            BrandedServing s = serving.get();
            String household = s.householdText() == null || s.householdText().equalsIgnoreCase("amount per serving")
                    ? "" : ", " + s.householdText();
            lines.add(msg(MessageKey.FOOD_CARD_PER_SERVING, locale, weight(s.servingSize(), s.servingUnit(), unit, locale),
                    household, nutrients(s.perServing(), locale)));
        } else {
            foods.defaultPortion(food.id()).ifPresent(portion -> lines.add(portionLine(food, portion, locale, unit)));
        }
        if (gtin != null) {
            lines.add(msg(MessageKey.FOOD_CARD_BARCODE, locale, Gtin.toEan13(gtin)));
        }
        if (food.source() == FoodSource.USER) {
            lines.add(msg(MessageKey.FOOD_CARD_SOURCE, locale, msg(MessageKey.FOOD_SOURCE_USER, locale),
                    msg(MessageKey.FOOD_CONFIDENCE_USER, locale)));
        } else {
            lines.add(msg(MessageKey.FOOD_CARD_SOURCE, locale, sourceName(food.source(), locale) + " #" + food.sourceRef(),
                    confidence(food.confidence(), locale)));
        }
        return String.join("\n", lines);
    }

    /** Card text of an Open Food Facts product: lower-confidence tag and ODbL attribution. */
    public String offCard(OffProduct product, Locale locale, DisplayUnit unit) {
        List<String> lines = new ArrayList<>();
        lines.add(product.productName() == null ? Gtin.toEan13(product.code()) : product.productName());
        if (product.brands() != null) {
            lines.add(msg(MessageKey.FOOD_CARD_BRAND, locale, product.brands()));
        }
        lines.add(msg(MessageKey.FOOD_CARD_STATE, locale, msg(MessageKey.FOOD_TAG_PACKAGED, locale) + " · "
                + msg(MessageKey.FOOD_TAG_LOWER_CONFIDENCE, locale)));
        lines.add(msg(MessageKey.FOOD_CARD_PER_100, locale, unit("g", locale), nutrients(product.per100(), locale)));
        if (unit == DisplayUnit.OZ) {
            lines.add(perOunceLine(product.per100(), locale));
        }
        if (product.servingQuantity() != null && product.servingQuantity() > 0) {
            String description = product.servingSize() == null ? "1" : product.servingSize();
            lines.add(msg(MessageKey.FOOD_CARD_PER_OFF_SERVING, locale, description,
                    weight(product.servingQuantity(), "g", unit, locale),
                    nutrients(product.per100().forGrams(product.servingQuantity()), locale)));
        }
        lines.add(msg(MessageKey.FOOD_CARD_BARCODE, locale, Gtin.toEan13(product.code())));
        lines.add(msg(MessageKey.FOOD_CARD_SOURCE, locale, msg(MessageKey.FOOD_SOURCE_OFF, locale),
                confidence(FoodSource.OFF.confidence(), locale)));
        lines.add(msg(MessageKey.FOOD_OFF_ATTRIBUTION, locale));
        return String.join("\n", lines);
    }

    private String portionLine(FoodItem food, FoodPortion portion, Locale locale, DisplayUnit unit) {
        return msg(MessageKey.FOOD_CARD_PER_PORTION, locale, portion.description(),
                weight(portion.gramWeight(), food.basisUnit(), unit, locale),
                nutrients(food.per100().forGrams(portion.gramWeight()), locale));
    }

    private String perOunceLine(Nutrients per100, Locale locale) {
        return msg(MessageKey.FOOD_CARD_PER_OZ, locale, number(Units.GRAMS_PER_OUNCE, 2),
                nutrients(per100.forGrams(Units.GRAMS_PER_OUNCE), locale));
    }

    /** "158 g", or "5.6 oz" for an ounce user when the amount is in grams. */
    private String weight(Double amount, String amountUnit, DisplayUnit unit, Locale locale) {
        if (unit == DisplayUnit.OZ && "g".equals(amountUnit) && amount != null) {
            return number(Units.gramsToOunces(amount), 1) + " " + msg(MessageKey.UNIT_OZ, locale);
        }
        return number(amount, 1) + " " + unit(amountUnit, locale);
    }

    /** Text of a search result button: name · kcal per 100 · state tag. */
    public String buttonText(FoodSearchResult result, Locale locale) {
        String name = result.type() == FoodSearchResult.Type.USER_RECIPE ? "🍲 " + result.name() : result.name();
        if (result.brand() != null && result.source() == FoodSource.FDC_BRANDED) {
            name = result.brand() + " " + name;
        }
        if (name.length() > BUTTON_NAME_MAX) {
            name = name.substring(0, BUTTON_NAME_MAX - 1).strip() + "…";
        }
        StringBuilder text = new StringBuilder(name).append(" · ")
                .append(number(result.kcalPer100(), 0)).append(' ').append(msg(MessageKey.FOOD_KCAL, locale));
        if ("ml".equals(result.basisUnit())) {
            text.append("/100 ").append(unit("ml", locale));
        }
        String tag = stateTag(result.state(), result.source(), locale);
        if (tag != null) {
            text.append(" · ").append(tag);
        }
        return text.toString();
    }

    /** "raw", "cooked", "packaged"…; null when the state is unknown. */
    public String stateTag(PrepState state, FoodSource source, Locale locale) {
        if (source == FoodSource.FDC_BRANDED || source == FoodSource.OFF) {
            return msg(MessageKey.FOOD_TAG_PACKAGED, locale);
        }
        return switch (state) {
            case RAW -> msg(MessageKey.FOOD_TAG_RAW, locale);
            case DRY -> msg(MessageKey.FOOD_TAG_DRY, locale);
            case COOKED -> msg(MessageKey.FOOD_TAG_COOKED, locale);
            case PREPARED -> msg(MessageKey.FOOD_TAG_PREPARED, locale);
            case AS_SOLD -> msg(MessageKey.FOOD_TAG_PACKAGED, locale);
            case UNKNOWN -> null;
        };
    }

    private String nutrients(Nutrients n, Locale locale) {
        return msg(MessageKey.FOOD_CARD_NUTRIENTS, locale, number(n.kcal(), 0), number(n.protein(), 1),
                number(n.fat(), 1), number(n.carbs(), 1));
    }

    private String unit(String unit, Locale locale) {
        return switch (unit == null ? "" : unit) {
            case "g" -> msg(MessageKey.FOOD_UNIT_G, locale);
            case "ml" -> msg(MessageKey.FOOD_UNIT_ML, locale);
            default -> unit == null ? "" : unit;
        };
    }

    public String sourceName(FoodSource source, Locale locale) {
        return switch (source) {
            case FDC_FOUNDATION -> msg(MessageKey.FOOD_SOURCE_FDC_FOUNDATION, locale);
            case FDC_SR_LEGACY -> msg(MessageKey.FOOD_SOURCE_FDC_SR_LEGACY, locale);
            case FDC_FNDDS -> msg(MessageKey.FOOD_SOURCE_FDC_FNDDS, locale);
            case FDC_BRANDED -> msg(MessageKey.FOOD_SOURCE_FDC_BRANDED, locale);
            case OFF -> msg(MessageKey.FOOD_SOURCE_OFF, locale);
            default -> source.dbValue();
        };
    }

    private String confidence(int tier, Locale locale) {
        if (tier >= FoodSource.FDC_SR_LEGACY.confidence()) {
            return msg(MessageKey.FOOD_CONFIDENCE_HIGH, locale);
        }
        return tier >= FoodSource.FDC_BRANDED.confidence()
                ? msg(MessageKey.FOOD_CONFIDENCE_MEDIUM, locale)
                : msg(MessageKey.FOOD_CONFIDENCE_LOW, locale);
    }

    /** Rounded for display without trailing zeros; "—" when unknown. */
    public static String number(Double value, int decimals) {
        if (value == null) {
            return MISSING;
        }
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private String msg(MessageKey key, Locale locale, Object... args) {
        String template = messages.getMessage(key, locale);
        return args.length == 0 ? template : String.format(template, args);
    }

    private SendMessage text(CustomUpdate update, String text) {
        SendMessage message = new SendMessage();
        message.setChatId(update.getChatId());
        message.setText(text);
        return message;
    }
}
