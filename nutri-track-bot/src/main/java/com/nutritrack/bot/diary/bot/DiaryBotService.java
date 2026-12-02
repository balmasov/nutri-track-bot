package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.Totals;
import com.nutritrack.bot.diary.model.UserProfile;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The {@code /today} screen (one message, edited in place), its entry editor, copy/save actions and
 * the confirmation shown after logging. Totals are sums of the entries' snapshots; no targets.
 */
@Service
public class DiaryBotService {

    public static final String FEATURE = "diary";
    public static final String DAY = "day";
    public static final String EDIT = "edit";
    public static final String ENTRY = "e";
    public static final String GRAMS = "g";
    public static final String MEAL = "m";
    public static final String DELETE = "del";
    public static final String UNDO = "undo";
    public static final String SAVE = "save";
    public static final String SAVE_MEAL = "sv";
    public static final String COPY_MEAL_MENU = "cpm";
    public static final String COPY_MEAL = "cp";
    public static final String COPY_DAY = "cpd";

    private final DiaryService diary;
    private final DiaryTexts t;

    public DiaryBotService(DiaryService diary, DiaryTexts t) {
        this.diary = diary;
        this.t = t;
    }

    /** One day: entries grouped by meal with grams and kcal, totals, navigation and actions. */
    public Screen day(UserProfile profile, Locale locale, LocalDate date) {
        LocalDate today = profile.today(diary.clock());
        List<DiaryEntry> entries = diary.day(profile.userId(), date);
        StringBuilder text = new StringBuilder(dayText(profile, locale, date, today, entries));

        Screen.Rows rows = new Screen.Rows();
        List<InlineKeyboardButton> nav = new ArrayList<>();
        nav.add(Screen.button("◀", CallbackData.of(FEATURE, DAY, CallbackIds.date(date.minusDays(1)))));
        if (!date.equals(today)) {
            nav.add(Screen.button(t.msg(MessageKey.BUTTON_TODAY, locale), CallbackData.of(FEATURE, DAY, CallbackIds.date(today))));
        }
        if (date.isBefore(today)) {
            nav.add(Screen.button("▶", CallbackData.of(FEATURE, DAY, CallbackIds.date(date.plusDays(1)))));
        }
        rows.row(nav);
        if (!entries.isEmpty()) {
            rows.row(Screen.button(t.msg(MessageKey.TODAY_EDIT, locale), CallbackData.of(FEATURE, EDIT, CallbackIds.date(date))),
                    Screen.button(t.msg(MessageKey.TODAY_SAVE_MEAL, locale), CallbackData.of(FEATURE, SAVE, CallbackIds.date(date))));
            if (!date.equals(today)) {
                rows.row(Screen.button(t.msg(MessageKey.TODAY_COPY_MEAL, locale),
                                CallbackData.of(FEATURE, COPY_MEAL_MENU, CallbackIds.date(date))),
                        Screen.button(t.msg(MessageKey.TODAY_COPY_DAY, locale),
                                CallbackData.of(FEATURE, COPY_DAY, CallbackIds.date(date))));
            }
        }
        return new Screen(text.toString(), rows.build());
    }

    /** The day's entries by meal and the totals; lite mode totals only kcal and protein. */
    public String dayText(UserProfile profile, Locale locale, LocalDate date, LocalDate today, List<DiaryEntry> entries) {
        DisplayUnit unit = profile.displayUnit();
        boolean lite = profile.lite();
        StringBuilder text = new StringBuilder(date.equals(today)
                ? t.msg(MessageKey.TODAY_TITLE_TODAY, locale, t.date(date, locale))
                : t.date(date, locale));
        if (lite) {
            text.append(" · ").append(t.msg(MessageKey.LITE_TAG, locale));
        }
        if (entries.isEmpty()) {
            return text.append("\n\n").append(t.msg(lite ? MessageKey.TODAY_LITE_EMPTY : MessageKey.TODAY_EMPTY, locale))
                    .toString();
        }
        Map<Meal, List<DiaryEntry>> byMeal = byMeal(entries);
        byMeal.forEach((meal, mealEntries) -> {
            Totals mealTotals = Totals.of(mealEntries);
            text.append("\n\n").append(t.msg(MessageKey.TODAY_MEAL, locale, t.meal(meal, locale),
                    t.kcal(mealTotals.kcal(), locale)));
            for (DiaryEntry entry : mealEntries) {
                text.append("\n• ").append(t.entryLine(entry, unit, locale));
            }
        });
        Totals totals = Totals.of(entries);
        text.append("\n\n").append(t.msg(MessageKey.TODAY_TOTAL, locale,
                t.nutrients(lite, totals.kcal(), totals.protein(), totals.fat(), totals.carbs(), locale)));
        boolean incomplete = lite
                ? entries.stream().anyMatch(e -> e.kcal() == null || e.protein() == null)
                : totals.incomplete();
        if (incomplete) {
            text.append("\n").append(t.msg(MessageKey.TODAY_INCOMPLETE, locale));
        }
        return text.toString();
    }

    /** The day with one button per entry. */
    public Screen editList(UserProfile profile, Locale locale, LocalDate date) {
        List<DiaryEntry> entries = diary.day(profile.userId(), date);
        Screen.Rows rows = new Screen.Rows();
        for (DiaryEntry entry : entries) {
            rows.row(Screen.button(t.meal(entry.meal(), locale) + ": " + t.entryButton(entry, profile.displayUnit(), locale),
                    CallbackData.of(FEATURE, ENTRY, entry.id())));
        }
        rows.row(Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, DAY, CallbackIds.date(date))));
        String text = dayText(profile, locale, date, profile.today(diary.clock()), entries)
                + "\n\n" + t.msg(MessageKey.TODAY_CHOOSE_ENTRY, locale);
        return new Screen(text, rows.build());
    }

    /** Editor of one entry: amount ±, meal, delete. */
    public Screen entryEditor(UserProfile profile, Locale locale, DiaryEntry entry) {
        DisplayUnit unit = profile.displayUnit();
        StringBuilder text = new StringBuilder(t.description(entry, locale)).append('\n');
        if (entry.grams() != null) {
            text.append(t.amount(entry.grams(), unit, locale)).append(" · ");
        }
        text.append(t.meal(entry.meal(), locale)).append('\n')
                .append(t.nutrients(profile.lite(), entry.kcal(), entry.protein(), entry.fat(), entry.carbs(), locale));

        Screen.Rows rows = new Screen.Rows();
        if (entry.grams() != null) {
            List<InlineKeyboardButton> deltas = new ArrayList<>();
            for (double delta : deltas(unit)) {
                double grams = com.nutritrack.bot.diary.model.Units.toGrams(delta, unit);
                deltas.add(Screen.button(t.delta(delta, unit, locale),
                        CallbackData.of(FEATURE, GRAMS, entry.id() + "_" + DiaryTexts.number(grams, 1))));
            }
            rows.row(deltas);
        }
        rows.row(mealButtons(locale, entry.meal(), meal -> CallbackData.of(FEATURE, MEAL, entry.id() + "_" + meal.code())));
        rows.row(Screen.button(t.msg(MessageKey.BUTTON_DELETE, locale), CallbackData.of(FEATURE, DELETE, entry.id())),
                Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, DAY, CallbackIds.date(entry.localDate()))));
        return new Screen(text.toString(), rows.build());
    }

    /** Meals of a day that have entries, as buttons for saving or copying. */
    public Screen chooseMeal(UserProfile profile, Locale locale, LocalDate date, String action, MessageKey question) {
        List<DiaryEntry> entries = diary.day(profile.userId(), date);
        Screen.Rows rows = new Screen.Rows();
        byMeal(entries).forEach((meal, list) -> rows.row(Screen.button(
                t.meal(meal, locale) + " (" + list.size() + ")",
                CallbackData.of(FEATURE, action, CallbackIds.dateMeal(date, meal)))));
        rows.row(Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, DAY, CallbackIds.date(date))));
        return new Screen(t.date(date, locale) + "\n" + t.msg(question, locale), rows.build());
    }

    /** Shown after logging: what was logged, today's total so far, Undo (5 minutes) and Today. */
    public Screen confirmation(UserProfile profile, Locale locale, DiaryService.Logged logged) {
        List<DiaryEntry> entries = logged.entries();
        boolean oneMeal = entries.stream().map(DiaryEntry::meal).distinct().count() == 1;
        StringBuilder text = new StringBuilder(oneMeal
                ? t.msg(MessageKey.LOGGED_HEADER, locale, t.meal(entries.get(0).meal(), locale))
                : t.msg(MessageKey.LOGGED_HEADER_ANY, locale));
        for (DiaryEntry entry : entries) {
            text.append("\n• ").append(t.entryLine(entry, profile.displayUnit(), locale));
        }
        LocalDate today = profile.today(diary.clock());
        if (logged.date().equals(today)) {
            Totals totals = Totals.of(diary.day(profile.userId(), today));
            text.append("\n\n").append(t.msg(MessageKey.LOGGED_TODAY_TOTAL, locale, t.kcal(totals.kcal(), locale)));
        }
        Screen.Rows rows = new Screen.Rows().row(
                Screen.button(t.msg(MessageKey.BUTTON_UNDO, locale), CallbackData.of(FEATURE, UNDO, logged.batchId())),
                Screen.button(t.msg(MessageKey.BUTTON_TODAY, locale), CallbackData.of(FEATURE, DAY, CallbackIds.date(logged.date()))));
        return new Screen(text.toString(), rows.build());
    }

    public Screen undone(UserProfile profile, Locale locale, List<DiaryEntry> entries) {
        StringBuilder text = new StringBuilder(t.msg(MessageKey.UNDONE, locale));
        for (DiaryEntry entry : entries) {
            text.append("\n• ").append(t.entryLine(entry, profile.displayUnit(), locale));
        }
        return new Screen(text.toString(), new Screen.Rows().row(Screen.button(t.msg(MessageKey.BUTTON_TODAY, locale),
                CallbackData.of(FEATURE, DAY, CallbackIds.date(profile.today(diary.clock()))))).build());
    }

    /** One button per meal; the current one is marked. */
    public List<InlineKeyboardButton> mealButtons(Locale locale, Meal current,
                                                  java.util.function.Function<Meal, CallbackData> data) {
        List<InlineKeyboardButton> buttons = new ArrayList<>();
        for (Meal meal : Meal.values()) {
            String name = t.meal(meal, locale);
            buttons.add(Screen.button(meal == current ? "• " + name : name, data.apply(meal)));
        }
        return buttons;
    }

    /** Steps of the ± buttons in the display unit: ±10/±50 g or ±0.5/±2 oz. */
    public static double[] deltas(DisplayUnit unit) {
        return unit == DisplayUnit.OZ ? new double[]{-2, -0.5, 0.5, 2} : new double[]{-50, -10, 10, 50};
    }

    private static Map<Meal, List<DiaryEntry>> byMeal(List<DiaryEntry> entries) {
        Map<Meal, List<DiaryEntry>> byMeal = new EnumMap<>(Meal.class);
        for (DiaryEntry entry : entries) {
            byMeal.computeIfAbsent(entry.meal(), m -> new ArrayList<>()).add(entry);
        }
        return byMeal;
    }
}
