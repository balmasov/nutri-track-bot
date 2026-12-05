package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.service.message.MessageService;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Shared formatting of diary screens: amounts in the user's unit, nutrients, meals, entries. */
@Component
public class DiaryTexts {

    public static final int BUTTON_NAME_MAX = 40;
    private static final String MISSING = "—";

    private final MessageService messages;

    public DiaryTexts(MessageService messages) {
        this.messages = messages;
    }

    public String msg(MessageKey key, Locale locale, Object... args) {
        String template = messages.getMessage(key, locale);
        return args.length == 0 ? template : String.format(template, args);
    }

    public String meal(Meal meal, Locale locale) {
        return msg(switch (meal) {
            case BREAKFAST -> MessageKey.MEAL_BREAKFAST;
            case LUNCH -> MessageKey.MEAL_LUNCH;
            case DINNER -> MessageKey.MEAL_DINNER;
            case SNACK -> MessageKey.MEAL_SNACK;
        }, locale);
    }

    /** "60 g", "8.5 g", "2.1 oz". */
    public String amount(double grams, DisplayUnit unit, Locale locale) {
        if (unit == DisplayUnit.OZ) {
            return number(Units.gramsToOunces(grams), 1) + " " + msg(MessageKey.UNIT_OZ, locale);
        }
        return number(grams, grams < 10 ? 1 : 0) + " " + msg(MessageKey.FOOD_UNIT_G, locale);
    }

    /** "+10 g", "−0.5 oz" for a change given in the display unit. */
    public String delta(double displayDelta, DisplayUnit unit, Locale locale) {
        String sign = displayDelta < 0 ? "−" : "+";
        String unitText = unit == DisplayUnit.OZ ? msg(MessageKey.UNIT_OZ, locale) : msg(MessageKey.FOOD_UNIT_G, locale);
        return sign + number(Math.abs(displayDelta), 1) + " " + unitText;
    }

    /** "1 serving (40 g)", "½ serving (20 g)", "2 servings (80 g)"; ml servings stay in ml. */
    public String servings(double servings, double servingSize, String servingUnit, DisplayUnit unit, Locale locale) {
        double total = servings * servingSize;
        String amount = "ml".equals(servingUnit)
                ? number(total, 0) + " " + msg(MessageKey.FOOD_UNIT_ML, locale)
                : amount(total, unit, locale);
        return msg(servingsKey(servings), locale, servingsNumber(servings), amount);
    }

    /** "−½ serving", "+½ serving". */
    public String servingsDelta(double delta, Locale locale) {
        return (delta < 0 ? "−" : "+") + msg(MessageKey.LOG_SERVINGS_DELTA, locale, servingsNumber(Math.abs(delta)));
    }

    /** "½", "1", "1½", "2.25". */
    public static String servingsNumber(double servings) {
        double whole = Math.floor(servings);
        if (Math.abs(servings - whole - 0.5) < 1e-9) {
            return whole == 0 ? "½" : number(whole, 0) + "½";
        }
        return number(servings, 2);
    }

    /** Plural forms: part (½), one, few (Russian 2–4 and fractions), many. */
    private static MessageKey servingsKey(double servings) {
        if (servings < 1) {
            return MessageKey.LOG_SERVINGS_PART;
        }
        if (servings == 1) {
            return MessageKey.LOG_SERVINGS_ONE;
        }
        boolean whole = servings == Math.floor(servings);
        long n = (long) servings;
        // Russian: 2–4 (and fractions) "порции", 5+ "порций"
        return !whole || (n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 12 || n % 100 > 14))
                ? MessageKey.LOG_SERVINGS_FEW : MessageKey.LOG_SERVINGS_MANY;
    }

    public String nutrients(Double kcal, Double protein, Double fat, Double carbs, Locale locale) {
        return msg(MessageKey.FOOD_CARD_NUTRIENTS, locale, number(kcal, 0), number(protein, 1), number(fat, 1),
                number(carbs, 1));
    }

    /** Lite mode shows only kcal and protein. */
    public String nutrients(boolean lite, Double kcal, Double protein, Double fat, Double carbs, Locale locale) {
        return lite ? msg(MessageKey.LITE_NUTRIENTS, locale, number(kcal, 0), number(protein, 1))
                : nutrients(kcal, protein, fat, carbs, locale);
    }

    public String kcal(Double kcal, Locale locale) {
        return number(kcal, 0) + " " + msg(MessageKey.FOOD_KCAL, locale);
    }

    public String description(DiaryEntry entry, Locale locale) {
        return entry.quickAdd() && DiaryService.QUICK_ADD_DESCRIPTION.equals(entry.description())
                ? msg(MessageKey.QUICK_ADD, locale) : entry.description();
    }

    /** "Oatmeal, dry — 60 g · 228 kcal" / "Quick add · 350 kcal". */
    public String entryLine(DiaryEntry entry, DisplayUnit unit, Locale locale) {
        String amount = entry.grams() == null ? "" : " — " + amount(entry.grams(), unit, locale);
        return description(entry, locale) + amount + " · " + kcal(entry.kcal(), locale);
    }

    /** Short text for a button: "Oatmeal, dry · 60 g". */
    public String entryButton(DiaryEntry entry, DisplayUnit unit, Locale locale) {
        String amount = entry.grams() == null ? kcal(entry.kcal(), locale) : amount(entry.grams(), unit, locale);
        return shorten(description(entry, locale), BUTTON_NAME_MAX) + " · " + amount;
    }

    public String date(LocalDate date, Locale locale) {
        return DateTimeFormatter.ofPattern(msg(MessageKey.TODAY_DATE_PATTERN, locale), locale).format(date);
    }

    public static String shorten(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1).strip() + "…";
    }

    /** Rounded for display without trailing zeros; "—" when unknown. */
    public static String number(Double value, int decimals) {
        if (value == null) {
            return MISSING;
        }
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
