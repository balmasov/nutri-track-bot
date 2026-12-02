package com.nutritrack.bot.service.step.impl.command;

import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.bot.RecipeBotService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import static com.nutritrack.bot.config.MessageKey.RECIPE_DELETE_HINT;

/** {@code /delete}: the recipe list; a recipe is removed with 🗄 Archive on its card. */
@Component
public class DeleteCommandHandler implements CommandHandler {

    private final RecipeBotService recipes;
    private final UserProfileService profiles;
    private final MessageService messages;

    public DeleteCommandHandler(RecipeBotService recipes, UserProfileService profiles, MessageService messages) {
        this.recipes = recipes;
        this.profiles = profiles;
        this.messages = messages;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        return recipes.list(profiles.getOrCreate(update.getTelegramUser().getId()), update.getLocale(),
                messages.getMessage(RECIPE_DELETE_HINT, update.getLocale())).send(update.getChatId());
    }

    @Override
    public Command command() {
        return Command.DELETE;
    }
}
