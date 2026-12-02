package com.nutritrack.bot.reminder.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.CallbackIds;
import com.nutritrack.bot.diary.bot.DiaryBotService;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.RepeatBotService;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.DiaryEntry;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.reminder.ReminderKind;
import com.nutritrack.bot.reminder.ReminderPolicy;
import com.nutritrack.bot.reminder.ReminderProperties;
import com.nutritrack.bot.reminder.ReminderSettings;
import com.nutritrack.bot.reminder.TimeInput;
import org.springframework.stereotype.Service;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Texts and buttons of {@code /reminders} (callback feature {@code rem}), of the reminder messages and of the
 * evening summary. Wording is neutral: no streaks, no judgment.
 */
@Service
public class ReminderBotService {

    public static final String FEATURE = "rem";
    public static final String MENU = "menu";
    public static final String ALL = "all";
    public static final String PICK = "pick";
    public static final String TIME = "t";
    public static final String TYPE = "type";
    public static final String WEEKENDS = "wkd";
    public static final String WEEK_DAY = "wd";
    public static final String SNOOZE = "snz";
    public static final String MUTE = "mute";
    public static final String OFF = "off";

    /** Times offered as buttons; those inside the quiet hours are left out. */
    static final List<LocalTime> BREAKFAST_TIMES = times("08:00", "08:30", "09:00", "09:30", "10:00");
    static final List<LocalTime> LUNCH_TIMES = times("11:30", "12:00", "12:30", "13:00", "13:30");
    static final List<LocalTime> DINNER_TIMES = times("18:00", "18:30", "19:00", "19:30", "20:00");
    static final List<LocalTime> SUMMARY_TIMES = times("20:00", "20:30", "21:00", "21:30");
    static final List<LocalTime> WEEKLY_TIMES = times("09:00", "12:00", "18:00", "20:00");

    private final DiaryTexts t;
    private final DiaryService diary;
    private final DiaryBotService screens;
    private final ReminderProperties properties;
    private final ReminderPolicy policy;

    public ReminderBotService(DiaryTexts t, DiaryService diary, DiaryBotService screens, ReminderProperties properties) {
        this.t = t;
        this.diary = diary;
        this.screens = screens;
        this.properties = properties;
        this.policy = properties.policy();
    }

    public ReminderPolicy policy() {
        return policy;
    }

    // --- /reminders ----------------------------------------------------------------------------------

    public Screen settings(ReminderSettings s, UserProfile profile, Locale locale) {
        String state = t.msg(s.enabled() ? MessageKey.REMINDERS_ON : MessageKey.REMINDERS_OFF, locale);
        StringBuilder text = new StringBuilder(t.msg(MessageKey.REMINDERS_TITLE, locale, state, properties.maxPerDay(),
                time(properties.quietStart(), locale), time(properties.quietEnd(), locale), profile.zone().getId()));
        text.append("\n");
        for (ReminderKind kind : List.of(ReminderKind.BREAKFAST, ReminderKind.LUNCH, ReminderKind.DINNER,
                ReminderKind.SUMMARY)) {
            text.append("\n").append(t.msg(MessageKey.REMINDERS_LINE, locale, name(kind, locale), value(s, kind, locale)));
        }
        text.append("\n").append(t.msg(MessageKey.REMINDERS_LINE, locale, t.msg(MessageKey.REMINDERS_WEEKENDS, locale),
                onOff(s.weekendNudges(), locale)));
        text.append("\n").append(t.msg(MessageKey.REMINDERS_LINE, locale, name(ReminderKind.WEEKLY, locale),
                value(s, ReminderKind.WEEKLY, locale)));

        Screen.Rows rows = new Screen.Rows();
        rows.row(Screen.button(t.msg(s.enabled() ? MessageKey.REMINDERS_BUTTON_DISABLE : MessageKey.REMINDERS_BUTTON_ENABLE,
                locale), CallbackData.of(FEATURE, ALL, s.enabled() ? "0" : "1")));
        List<InlineKeyboardButton> meals = new ArrayList<>();
        for (ReminderKind kind : ReminderKind.meals()) {
            meals.add(pickButton(s, kind, locale));
        }
        rows.row(meals);
        rows.row(pickButton(s, ReminderKind.SUMMARY, locale),
                Screen.button(t.msg(MessageKey.REMINDERS_WEEKENDS, locale) + ": " + onOff(s.weekendNudges(), locale),
                        CallbackData.of(FEATURE, WEEKENDS)));
        rows.row(pickButton(s, ReminderKind.WEEKLY, locale));
        return new Screen(text.toString(), rows.build());
    }

    /** Time choice of one kind; for the weekly report also the day. */
    public Screen picker(ReminderSettings s, ReminderKind kind, Locale locale) {
        Screen.Rows rows = new Screen.Rows();
        String text;
        if (kind == ReminderKind.WEEKLY) {
            text = t.msg(MessageKey.REMINDERS_PICK_WEEKLY, locale);
            List<InlineKeyboardButton> days = new ArrayList<>();
            for (DayOfWeek day : DayOfWeek.values()) {
                boolean selected = s.weeklyEnabled() && day == s.weeklyDay();
                days.add(Screen.button(mark(selected, day.getDisplayName(TextStyle.SHORT, locale)),
                        CallbackData.of(FEATURE, WEEK_DAY, day.getValue())));
                if (days.size() == 4) {
                    rows.row(days);
                    days = new ArrayList<>();
                }
            }
            rows.row(days);
        } else {
            text = t.msg(MessageKey.REMINDERS_PICK, locale, name(kind, locale));
        }
        LocalTime current = kind != ReminderKind.WEEKLY || s.weeklyEnabled() ? s.time(kind) : null;
        List<InlineKeyboardButton> times = new ArrayList<>();
        for (LocalTime time : presets(kind)) {
            if (!policy.allowedTime(time)) {
                continue;
            }
            times.add(Screen.button(mark(time.equals(current), time(time, locale)),
                    CallbackData.of(FEATURE, TIME, kind.code() + "_" + TimeInput.code(time))));
            if (times.size() == 3) {
                rows.row(times);
                times = new ArrayList<>();
            }
        }
        rows.row(times);
        boolean off = kind == ReminderKind.WEEKLY ? !s.weeklyEnabled() : s.time(kind) == null;
        rows.row(Screen.button(t.msg(MessageKey.REMINDERS_BUTTON_OTHER, locale), CallbackData.of(FEATURE, TYPE, kind.code())),
                Screen.button(mark(off, t.msg(MessageKey.REMINDERS_BUTTON_NONE, locale)),
                        CallbackData.of(FEATURE, TIME, kind.code() + "_" + OFF)));
        rows.row(Screen.button(t.msg(MessageKey.BUTTON_BACK, locale), CallbackData.of(FEATURE, MENU)));
        return new Screen(text, rows.build());
    }

    // --- bot-initiated messages ----------------------------------------------------------------------

    /** "Lunch time? …" with Repeat yesterday's lunch (if there was one), Recent, Snooze, Turn off. */
    public Screen mealReminder(UserProfile profile, Locale locale, ReminderKind kind) {
        Meal meal = kind.meal();
        MessageKey key = switch (meal) {
            case BREAKFAST -> MessageKey.REMINDER_BREAKFAST;
            case DINNER -> MessageKey.REMINDER_DINNER;
            default -> MessageKey.REMINDER_LUNCH;
        };
        LocalDate yesterday = profile.today(diary.clock()).minusDays(1);
        long yesterdayCount = diary.day(profile.userId(), yesterday).stream().filter(e -> e.meal() == meal).count();
        Screen.Rows rows = new Screen.Rows();
        if (yesterdayCount > 0) {
            rows.row(Screen.button(t.msg(MessageKey.REMINDER_BUTTON_YESTERDAY, locale,
                            t.meal(meal, locale).toLowerCase(locale), yesterdayCount),
                    CallbackData.of(RepeatBotService.FEATURE, RepeatBotService.YESTERDAY, meal.code())));
        }
        rows.row(Screen.button(t.msg(MessageKey.REMINDER_BUTTON_RECENT, locale),
                CallbackData.of(RepeatBotService.FEATURE, RepeatBotService.LIST, meal.code())));
        rows.row(Screen.button(t.msg(MessageKey.REMINDER_BUTTON_SNOOZE, locale, properties.snooze().toMinutes()),
                        CallbackData.of(FEATURE, SNOOZE, kind.code())),
                Screen.button(t.msg(MessageKey.REMINDER_BUTTON_MUTE, locale), CallbackData.of(FEATURE, MUTE, kind.code())));
        String text = t.msg(key, locale);
        if (profile.lite()) {
            // Lite mode: only the energy-dense part of the meal is asked for; Recent lists energy-dense items.
            text += "\n" + t.msg(MessageKey.REMINDER_LITE_HINT, locale);
        }
        return new Screen(text, rows.build());
    }

    /** Today's entries by meal and totals; "Log dinner?" when dinner is empty. */
    public Screen summary(UserProfile profile, Locale locale, LocalDate today) {
        List<DiaryEntry> entries = diary.day(profile.userId(), today);
        StringBuilder text = new StringBuilder(t.msg(MessageKey.SUMMARY_TITLE, locale)).append("\n\n")
                .append(screens.dayText(profile, locale, today, today, entries));
        Screen.Rows rows = new Screen.Rows();
        boolean dinnerLogged = entries.stream().anyMatch(e -> e.meal() == Meal.DINNER);
        if (!dinnerLogged) {
            text.append("\n\n").append(t.msg(MessageKey.SUMMARY_NO_DINNER, locale));
            rows.row(Screen.button(t.msg(MessageKey.SUMMARY_BUTTON_LOG_DINNER, locale),
                    CallbackData.of(RepeatBotService.FEATURE, RepeatBotService.LIST, Meal.DINNER.code())));
        }
        rows.row(Screen.button(t.msg(MessageKey.BUTTON_TODAY, locale),
                CallbackData.of(DiaryBotService.FEATURE, DiaryBotService.DAY, CallbackIds.date(today))));
        return new Screen(text.toString(), rows.build());
    }

    // --- formatting ----------------------------------------------------------------------------------

    public String name(ReminderKind kind, Locale locale) {
        return switch (kind) {
            case SUMMARY -> t.msg(MessageKey.REMINDERS_SUMMARY, locale);
            case WEEKLY -> t.msg(MessageKey.REMINDERS_WEEKLY, locale);
            default -> t.meal(kind.meal(), locale);
        };
    }

    public String time(LocalTime time, Locale locale) {
        return DateTimeFormatter.ofPattern(t.msg(MessageKey.TIME_PATTERN, locale), locale).format(time);
    }

    private String value(ReminderSettings s, ReminderKind kind, Locale locale) {
        if (kind == ReminderKind.WEEKLY) {
            return s.weeklyEnabled()
                    ? s.weeklyDay().getDisplayName(TextStyle.SHORT, locale) + " " + time(s.weeklyTime(), locale)
                    : t.msg(MessageKey.REMINDERS_OFF, locale);
        }
        LocalTime time = s.time(kind);
        return time == null ? t.msg(MessageKey.REMINDERS_OFF, locale) : time(time, locale);
    }

    private InlineKeyboardButton pickButton(ReminderSettings s, ReminderKind kind, Locale locale) {
        return Screen.button(name(kind, locale) + ": " + value(s, kind, locale),
                CallbackData.of(FEATURE, PICK, kind.code()));
    }

    private String onOff(boolean on, Locale locale) {
        return t.msg(on ? MessageKey.REMINDERS_ON : MessageKey.REMINDERS_OFF, locale);
    }

    private static String mark(boolean selected, String label) {
        return selected ? "• " + label : label;
    }

    static List<LocalTime> presets(ReminderKind kind) {
        return switch (kind) {
            case BREAKFAST -> BREAKFAST_TIMES;
            case LUNCH -> LUNCH_TIMES;
            case DINNER -> DINNER_TIMES;
            case SUMMARY -> SUMMARY_TIMES;
            case WEEKLY -> WEEKLY_TIMES;
        };
    }

    private static List<LocalTime> times(String... values) {
        return java.util.Arrays.stream(values).map(LocalTime::parse).toList();
    }
}
