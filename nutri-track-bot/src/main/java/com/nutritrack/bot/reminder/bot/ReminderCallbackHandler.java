package com.nutritrack.bot.reminder.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.reminder.ReminderKind;
import com.nutritrack.bot.reminder.ReminderProperties;
import com.nutritrack.bot.reminder.ReminderRepository;
import com.nutritrack.bot.reminder.ReminderScheduling;
import com.nutritrack.bot.reminder.ReminderSettings;
import com.nutritrack.bot.reminder.TimeInput;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.DayOfWeek;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Optional;

/**
 * Buttons of {@code /reminders} and of reminder messages ({@code rem:<action>:<id>}). Settings screens are
 * edited in place; every change re-syncs the user's scheduled jobs.
 */
@Component
public class ReminderCallbackHandler implements CallbackHandler {

    private final ReminderBotService screens;
    private final ReminderRepository repository;
    private final ReminderScheduling scheduling;
    private final UserProfileService profiles;
    private final ReminderProperties properties;
    private final DialogSteps dialog;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;
    private final Clock clock;

    public ReminderCallbackHandler(ReminderBotService screens, ReminderRepository repository,
                                   ReminderScheduling scheduling, UserProfileService profiles,
                                   ReminderProperties properties, DialogSteps dialog, DiaryTexts t,
                                   CountCaloriesBot bot, Clock clock) {
        this.screens = screens;
        this.repository = repository;
        this.scheduling = scheduling;
        this.profiles = profiles;
        this.properties = properties;
        this.dialog = dialog;
        this.t = t;
        this.bot = bot;
        this.clock = clock;
    }

    @Override
    public String feature() {
        return ReminderBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        Locale locale = update.getLocale();
        String id = data.id() == null ? "" : data.id();
        ReminderKind picker = null;
        switch (data.action()) {
            case ReminderBotService.MENU -> {
                // just show the settings
            }
            case ReminderBotService.ALL -> {
                repository.setEnabled(userId, "1".equals(id));
                scheduling.sync(userId);
            }
            case ReminderBotService.WEEKENDS -> {
                repository.setWeekendNudges(userId, !repository.get(userId).weekendNudges());
                scheduling.sync(userId);
            }
            case ReminderBotService.PICK -> {
                picker = ReminderKind.fromCode(id).orElse(null);
                if (picker == null) {
                    return Optional.empty();
                }
            }
            case ReminderBotService.WEEK_DAY -> {
                try {
                    repository.setWeeklyDay(userId, DayOfWeek.of(Integer.parseInt(id)));
                } catch (RuntimeException e) {
                    return Optional.empty();
                }
                scheduling.sync(userId);
                picker = ReminderKind.WEEKLY;
            }
            case ReminderBotService.TIME -> {
                String[] parts = id.split("_");
                Optional<ReminderKind> kind = parts.length == 2 ? ReminderKind.fromCode(parts[0]) : Optional.empty();
                if (kind.isEmpty()) {
                    return Optional.empty();
                }
                if (ReminderBotService.OFF.equals(parts[1])) {
                    repository.setTime(userId, kind.get(), null);
                } else {
                    Optional<LocalTime> time = TimeInput.fromCode(parts[1]).filter(screens.policy()::allowedTime);
                    if (time.isEmpty()) {
                        return Optional.empty();
                    }
                    repository.setTime(userId, kind.get(), time.get());
                    // Choosing a time means "I want this reminder": switch reminders on.
                    if (kind.get() != ReminderKind.WEEKLY && !repository.get(userId).enabled()) {
                        repository.setEnabled(userId, true);
                    }
                }
                scheduling.sync(userId);
            }
            case ReminderBotService.TYPE -> {
                Optional<ReminderKind> kind = ReminderKind.fromCode(id);
                if (kind.isEmpty()) {
                    return Optional.empty();
                }
                repository.setInputTarget(userId, kind.get());
                dialog.go(user, UserStep.REMINDER_TIME);
                return Optional.of(Screen.text(t.msg(MessageKey.REMINDERS_ASK_TIME, locale,
                        screens.name(kind.get(), locale))).send(update.getChatId()));
            }
            case ReminderBotService.SNOOZE -> {
                return ReminderKind.fromCode(id).filter(ReminderKind::isMeal).map(kind -> snooze(userId, kind, locale, update));
            }
            case ReminderBotService.MUTE -> {
                return ReminderKind.fromCode(id).map(kind -> {
                    repository.setTime(userId, kind, null);
                    scheduling.sync(userId);
                    return Screen.text(t.msg(MessageKey.REMINDER_MUTED, locale, screens.name(kind, locale)))
                            .send(update.getChatId());
                });
            }
            default -> {
                return Optional.empty();
            }
        }
        ReminderSettings settings = repository.get(userId);
        UserProfile profile = profiles.getOrCreate(userId);
        Screen screen = picker != null ? screens.picker(settings, picker, locale) : screens.settings(settings, profile, locale);
        bot.execute(screen.edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId()));
        return Optional.empty();
    }

    private SendMessage snooze(long userId, ReminderKind kind, Locale locale, CustomUpdate update) {
        UserProfile profile = profiles.getOrCreate(userId);
        Instant at = clock.instant().plus(properties.snooze());
        LocalTime local = at.atZone(profile.zone()).toLocalTime();
        if (!screens.policy().allowedTime(local)) {
            return Screen.text(t.msg(MessageKey.REMINDER_SNOOZE_QUIET, locale)).send(update.getChatId());
        }
        scheduling.snooze(userId, kind, at);
        return Screen.text(t.msg(MessageKey.REMINDER_SNOOZED, locale, screens.time(local, locale))).send(update.getChatId());
    }
}
