package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Optional;

/** Building a recipe version: each message is an ingredient with its amount ("buckwheat 200 g"). */
@Component
public class RecipeIngredientStep implements StepService {

    private final RecipeService recipes;
    private final RecipeBotService screens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;

    public RecipeIngredientStep(RecipeService recipes, RecipeBotService screens, UserProfileService profiles,
                                DialogSteps dialog) {
        this.recipes = recipes;
        this.screens = screens;
        this.profiles = profiles;
        this.dialog = dialog;
    }

    @Override
    public UserStep step() {
        return UserStep.RECIPE_INGREDIENTS;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        long userId = update.getTelegramUser().getId();
        Optional<RecipeVersion> current = recipes.current(userId);
        if (dialog.leavesDialog(update, update.getLocale()) || current.isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        return screens.ingredientFromText(profiles.getOrCreate(userId), update.getLocale(), current.get(),
                update.getUserMsg()).send(update.getChatId());
    }
}
