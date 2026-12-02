package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Locale;

/** "Other time zone" in /settings: the user types an IANA id such as {@code America/Phoenix}. */
@Component
public class TimezoneInputStep implements StepService {

    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final KeyboardService keyboards;
    private final DiaryTexts t;

    public TimezoneInputStep(UserProfileService profiles, DialogSteps dialog, KeyboardService keyboards, DiaryTexts t) {
        this.profiles = profiles;
        this.dialog = dialog;
        this.keyboards = keyboards;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.SETTINGS_TIMEZONE;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        if (dialog.leavesDialog(update, locale)) {
            return dialog.finishAndRoute(user, update);
        }
        String text = update.getUserMsg().strip();
        ZoneId zone;
        try {
            zone = ZoneId.of(text);
        } catch (DateTimeException e) {
            throw new WrongInputException(t.msg(MessageKey.SETTINGS_TZ_INVALID, locale, text).replace("%", "%%"));
        }
        profiles.setZone(update.getTelegramUser().getId(), zone);
        dialog.finish(user);
        return keyboards.createMainMenuKeyboard(update, MessageKey.SETTINGS_TZ_SET, zone.getId());
    }
}
