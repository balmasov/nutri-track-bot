package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.lite.LiteModeService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.entity_service.user_service.UserService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** Buttons of {@code /settings} ({@code set:<lang|tz|unit|mode>:<value>}); the settings message is edited in place. */
@Component
public class SettingsCallbackHandler implements CallbackHandler {

    private final SettingsBotService settings;
    private final UserProfileService profiles;
    private final UserService users;
    private final MainMenuKeyboard menu;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;
    private final LiteModeService lite;

    public SettingsCallbackHandler(SettingsBotService settings, UserProfileService profiles, UserService users,
                                   MainMenuKeyboard menu, DiaryTexts t, CountCaloriesBot bot, LiteModeService lite) {
        this.lite = lite;
        this.settings = settings;
        this.profiles = profiles;
        this.users = users;
        this.menu = menu;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return SettingsBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        String value = data.id() == null ? "" : data.id();
        Optional<SendMessage> reply = Optional.empty();
        switch (data.action()) {
            case SettingsBotService.LANGUAGE -> {
                if (!value.equals("en") && !value.equals("ru")) {
                    return Optional.empty();
                }
                profiles.setLanguage(userId, value);
                Locale locale = Locale.forLanguageTag(value);
                update.setLocale(locale);
                // The main menu labels change with the language: send the menu again.
                SendMessage message = Screen.text(t.msg(MessageKey.SETTINGS_SAVED, locale)).send(update.getChatId());
                message.setReplyMarkup(menu.mainMenu(userId, locale));
                reply = Optional.of(message);
            }
            case SettingsBotService.ZONE -> {
                if (SettingsBotService.OTHER_ZONE.equals(value)) {
                    users.setStep(user, UserStep.SETTINGS_TIMEZONE);
                    users.update(user);
                    return Optional.of(Screen.text(t.msg(MessageKey.SETTINGS_TZ_ASK, update.getLocale()))
                            .send(update.getChatId()));
                }
                SettingsBotService.UsZone.fromCode(value).ifPresent(z -> profiles.setZone(userId, z.zone()));
            }
            case SettingsBotService.UNIT -> profiles.setDisplayUnit(userId, "oz".equals(value) ? DisplayUnit.OZ : DisplayUnit.G);
            case SettingsBotService.MODE -> {
                if (!value.equals(UserProfile.FULL) && !value.equals(UserProfile.LITE)) {
                    return Optional.empty();
                }
                boolean toLite = value.equals(UserProfile.LITE);
                if (profiles.getOrCreate(userId).lite() != toLite) {
                    lite.setLite(userId, toLite);
                    // The quick row of the main menu changes with the mode: send the menu again.
                    SendMessage message = Screen.text(t.msg(toLite ? MessageKey.LITE_ON : MessageKey.LITE_OFF,
                            update.getLocale())).send(update.getChatId());
                    message.setReplyMarkup(menu.mainMenu(userId, update.getLocale()));
                    reply = Optional.of(message);
                }
            }
            default -> {
                return Optional.empty();
            }
        }
        UserProfile profile = profiles.getOrCreate(userId);
        bot.execute(settings.settings(profile, update.getLocale())
                .edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId()));
        return reply;
    }
}
