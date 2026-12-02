package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.DiaryRepository;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The main menu reply keyboard: Today, Log, Recent, Recipes, plus a row of the user's latest foods
 * ({@code ↻ Oatmeal 60 g}) so that logging a food again is one tap. The Recipes keyboard holds the
 * raw→cooked "Preparing"/"Eating" flows until prompt 04.
 */
@Component
public class MainMenuKeyboard {

    public static final String QUICK_PREFIX = "↻ ";
    static final int QUICK_COUNT = 3;
    static final int QUICK_NAME_MAX = 20;

    public enum Button { TODAY, LOG, RECENT, RECIPES, BACK }

    private final DiaryRepository repository;
    private final UserProfileService profiles;
    private final DiaryTexts t;

    public MainMenuKeyboard(DiaryRepository repository, UserProfileService profiles, DiaryTexts t) {
        this.repository = repository;
        this.profiles = profiles;
        this.t = t;
    }

    public ReplyKeyboardMarkup mainMenu(long userId, Locale locale) {
        List<KeyboardRow> rows = new ArrayList<>();
        List<RepeatCandidate> quick = repository.recentFoods(userId, QUICK_COUNT);
        if (!quick.isEmpty()) {
            UserProfile profile = profiles.getOrCreate(userId);
            KeyboardRow row = new KeyboardRow();
            quick.forEach(c -> row.add(quickLabel(c, profile, locale)));
            rows.add(row);
        }
        rows.add(row(t.msg(MessageKey.MENU_TODAY, locale), t.msg(MessageKey.MENU_LOG, locale)));
        rows.add(row(t.msg(MessageKey.MENU_RECENT, locale), t.msg(MessageKey.MENU_RECIPES, locale)));
        ReplyKeyboardMarkup markup = new ReplyKeyboardMarkup(rows);
        markup.setResizeKeyboard(true);
        markup.setIsPersistent(true);
        return markup;
    }

    public ReplyKeyboardMarkup recipes(Locale locale) {
        ReplyKeyboardMarkup markup = new ReplyKeyboardMarkup(List.of(
                row(t.msg(MessageKey.COOKING, locale), t.msg(MessageKey.EATING, locale)),
                row(t.msg(MessageKey.MENU_BACK, locale))));
        markup.setResizeKeyboard(true);
        markup.setOneTimeKeyboard(true);
        return markup;
    }

    public Optional<Button> match(String text, Locale locale) {
        if (text == null) {
            return Optional.empty();
        }
        String input = text.strip();
        for (Button button : Button.values()) {
            if (t.msg(key(button), locale).equalsIgnoreCase(input)) {
                return Optional.of(button);
            }
        }
        return Optional.empty();
    }

    /** The recent food a quick button stands for; empty if the label is stale. */
    public Optional<RepeatCandidate> quick(long userId, String text, Locale locale) {
        if (text == null || !text.startsWith(QUICK_PREFIX.strip())) {
            return Optional.empty();
        }
        UserProfile profile = profiles.getOrCreate(userId);
        return repository.recentFoods(userId, DiaryService.RECENT_LIMIT).stream()
                .filter(c -> quickLabel(c, profile, locale).equals(text.strip()))
                .findFirst();
    }

    String quickLabel(RepeatCandidate c, UserProfile profile, Locale locale) {
        return QUICK_PREFIX + DiaryTexts.shorten(c.description(), QUICK_NAME_MAX) + " "
                + t.amount(c.grams(), profile.displayUnit(), locale);
    }

    private static MessageKey key(Button button) {
        return switch (button) {
            case TODAY -> MessageKey.MENU_TODAY;
            case LOG -> MessageKey.MENU_LOG;
            case RECENT -> MessageKey.MENU_RECENT;
            case RECIPES -> MessageKey.MENU_RECIPES;
            case BACK -> MessageKey.MENU_BACK;
        };
    }

    private static KeyboardRow row(String... labels) {
        KeyboardRow row = new KeyboardRow();
        for (String label : labels) {
            row.add(label);
        }
        return row;
    }
}
