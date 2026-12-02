package com.nutritrack.bot.service.step.impl.command;

import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.entity_service.user_service.UserService;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import static com.nutritrack.bot.config.MessageKey.CANSEL_COMMAND_MSG;

/** {@code /cancel}: leaves any dialog and drops a recipe version that is being built. */
@Component
public class CancelCommandHandler implements CommandHandler {

    private final UserService userService;
    private final RecipeService recipes;
    private final KeyboardService keyboardService;

    public CancelCommandHandler(UserService userService, RecipeService recipes, KeyboardService keyboardService) {
        this.userService = userService;
        this.recipes = recipes;
        this.keyboardService = keyboardService;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        userService.get(user.getId())
                .filter(u -> u.getStep() != UserStep.STEEPLES)
                .ifPresent(u -> {
                    userService.setStep(u, UserStep.STEEPLES);
                    userService.update(u);
                });
        recipes.cancel(update.getTelegramUser().getId());
        return keyboardService.createMainMenuKeyboard(update, CANSEL_COMMAND_MSG);
    }

    @Override
    public Command command() {
        return Command.CANCEL;
    }
}
