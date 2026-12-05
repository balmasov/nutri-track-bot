package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /cookware}: pots and pans with their empty weight. */
@Component
public class CookwareCommandHandler implements CommandHandler {

    private final CookwareBotService screens;
    private final UserProfileService profiles;

    public CookwareCommandHandler(CookwareBotService screens, UserProfileService profiles) {
        this.screens = screens;
        this.profiles = profiles;
    }

    @Override
    public Command command() {
        return Command.COOKWARE;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        return screens.list(profiles.getOrCreate(update.getTelegramUser().getId()), update.getLocale(), null)
                .send(update.getChatId());
    }
}
