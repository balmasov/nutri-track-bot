package com.nutritrack.bot.reminder.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.reminder.ReminderKind;
import com.nutritrack.bot.reminder.ReminderProperties;
import com.nutritrack.bot.reminder.ReminderRepository;
import com.nutritrack.bot.reminder.ReminderScheduling;
import com.nutritrack.bot.reminder.ReminderSettings;
import com.nutritrack.bot.reminder.TimeInput;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.LocalTime;
import java.util.Locale;

/** {@code /reminders} → a time → ⌨️ Other time: the user types a time such as {@code 12:45} or {@code 7:30 pm}. */
@Component
public class ReminderTimeStep implements StepService {

    private final ReminderRepository repository;
    private final ReminderScheduling scheduling;
    private final ReminderBotService screens;
    private final ReminderProperties properties;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final KeyboardService keyboards;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public ReminderTimeStep(ReminderRepository repository, ReminderScheduling scheduling, ReminderBotService screens,
                            ReminderProperties properties, UserProfileService profiles, DialogSteps dialog,
                            KeyboardService keyboards, DiaryTexts t, CountCaloriesBot bot) {
        this.repository = repository;
        this.scheduling = scheduling;
        this.screens = screens;
        this.properties = properties;
        this.profiles = profiles;
        this.dialog = dialog;
        this.keyboards = keyboards;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public UserStep step() {
        return UserStep.REMINDER_TIME;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        ReminderKind kind = repository.get(userId).inputTarget();
        if (kind == null || dialog.leavesDialog(update, locale)) {
            repository.setInputTarget(userId, null);
            return dialog.finishAndRoute(user, update);
        }
        String text = update.getUserMsg().strip();
        LocalTime time = TimeInput.parse(text).orElseThrow(() -> new WrongInputException(
                t.msg(MessageKey.REMINDERS_TIME_INVALID, locale, text).replace("%", "%%")));
        if (!screens.policy().allowedTime(time)) {
            throw new WrongInputException(t.msg(MessageKey.REMINDERS_TIME_QUIET, locale, screens.time(time, locale),
                    screens.time(properties.quietStart(), locale), screens.time(properties.quietEnd(), locale))
                    .replace("%", "%%"));
        }
        repository.setTime(userId, kind, time);
        if (kind != ReminderKind.WEEKLY && !repository.get(userId).enabled()) {
            repository.setEnabled(userId, true);
        }
        repository.setInputTarget(userId, null);
        scheduling.sync(userId);
        dialog.finish(user);
        ReminderSettings settings = repository.get(userId);
        SendMessage done = keyboards.createMainMenuKeyboard(update, MessageKey.REMINDERS_TIME_SET,
                screens.name(kind, locale), screens.time(time, locale));
        bot.execute(done);
        return screens.settings(settings, profiles.getOrCreate(userId), locale).send(update.getChatId());
    }
}
