package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /settings}. */
@Component
public class SettingsCommandHandler implements CommandHandler {

    private final SettingsBotService settings;
    private final UserProfileService profiles;

    public SettingsCommandHandler(SettingsBotService settings, UserProfileService profiles) {
        this.settings = settings;
        this.profiles = profiles;
    }

    @Override
    public Command command() {
        return Command.SETTINGS;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        return settings.settings(profiles.getOrCreate(update.getTelegramUser().getId()), update.getLocale())
                .send(update.getChatId());
    }
}
