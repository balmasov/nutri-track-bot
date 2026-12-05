package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.SavedMeal;
import com.nutritrack.bot.diary.model.UserProfile;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The Recent screen: one tap logs a frequent/recent food with its last amount, yesterday's meal or a
 * saved meal to the selected meal (default: by the user's local time).
 */
@Service
public class RepeatBotService {

    public static final String FEATURE = "rep";
    public static final String LIST = "list";
    public static final String ENTRY = "e";
    public static final String YESTERDAY = "y";
    public static final String SAVED = "s";

    private final DiaryService diary;
    private final DiaryRepository repository;
    private final DiaryBotService screens;
    private final DiaryTexts t;

    public RepeatBotService(DiaryService diary, DiaryRepository repository, DiaryBotService screens, DiaryTexts t) {
        this.diary = diary;
        this.repository = repository;
        this.screens = screens;
        this.t = t;
    }

    public Screen recent(UserProfile profile, Locale locale, Meal meal) {
        long userId = profile.userId();
        boolean lite = profile.lite();
        List<RepeatCandidate> frequent = diary.frequent(userId, lite);
        Set<String> frequentItems = frequent.stream().map(RepeatCandidate::key).collect(Collectors.toSet());
        List<RepeatCandidate> recent = diary.recent(userId, lite).stream()
                .filter(c -> !frequentItems.contains(c.key()))
                .toList();
        LocalDate yesterday = profile.today(diary.clock()).minusDays(1);
        long yesterdayCount = diary.day(userId, yesterday).stream().filter(e -> e.meal() == meal).count();
        List<SavedMeal> saved = repository.savedMeals(userId);

        Screen.Rows rows = new Screen.Rows();
        rows.row(screens.mealButtons(locale, meal, m -> CallbackData.of(FEATURE, LIST, m.code())));
        for (RepeatCandidate c : frequent) {
            rows.row(Screen.button("★ " + label(c, profile, locale), entryData(c, meal)));
        }
        for (RepeatCandidate c : recent) {
            rows.row(Screen.button(label(c, profile, locale), entryData(c, meal)));
        }
        if (yesterdayCount > 0) {
            rows.row(Screen.button(t.msg(MessageKey.RECENT_YESTERDAY, locale, t.meal(meal, locale), yesterdayCount),
                    CallbackData.of(FEATURE, YESTERDAY, meal.code())));
        }
        for (SavedMeal s : saved) {
            rows.row(Screen.button("📌 " + DiaryTexts.shorten(s.name(), DiaryTexts.BUTTON_NAME_MAX) + " (" + s.items() + ")",
                    CallbackData.of(FEATURE, SAVED, s.id() + "_" + meal.code())));
        }
        boolean empty = frequent.isEmpty() && recent.isEmpty() && yesterdayCount == 0 && saved.isEmpty();
        String text = empty ? t.msg(lite ? MessageKey.RECENT_LITE_EMPTY : MessageKey.RECENT_EMPTY, locale)
                : t.msg(MessageKey.RECENT_TITLE, locale, t.meal(meal, locale));
        if (lite && !empty) {
            text += "\n" + t.msg(MessageKey.RECENT_LITE_HINT, locale);
        }
        return new Screen(text, rows.build());
    }

    public Optional<DiaryService.Logged> repeat(long userId, long entryId, Meal meal) {
        return diary.repeat(userId, entryId, meal);
    }

    public Optional<DiaryService.Logged> yesterday(long userId, Meal meal) {
        return diary.copyToToday(userId, diary.today(userId).minusDays(1), meal, meal);
    }

    public Optional<DiaryService.Logged> saved(long userId, long savedMealId, Meal meal) {
        return diary.logSavedMeal(userId, savedMealId, meal);
    }

    private String label(RepeatCandidate c, UserProfile profile, Locale locale) {
        return DiaryTexts.shorten(c.description(), DiaryTexts.BUTTON_NAME_MAX) + " · "
                + t.amount(c.grams(), profile.displayUnit(), locale);
    }

    private static CallbackData entryData(RepeatCandidate c, Meal meal) {
        return CallbackData.of(FEATURE, ENTRY, c.entryId() + "_" + meal.code());
    }
}
