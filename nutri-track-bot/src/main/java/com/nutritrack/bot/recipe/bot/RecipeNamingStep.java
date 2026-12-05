package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;

/** New recipe: the user types the dish name; then ingredients are asked. */
@Component
public class RecipeNamingStep implements StepService {

    private final RecipeService recipes;
    private final RecipeBotService screens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public RecipeNamingStep(RecipeService recipes, RecipeBotService screens, UserProfileService profiles,
                            DialogSteps dialog, DiaryTexts t) {
        this.recipes = recipes;
        this.screens = screens;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.RECIPE_NAMING;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        if (dialog.leavesDialog(update, locale)) {
            return dialog.finishAndRoute(user, update);
        }
        String name = update.getUserMsg().strip();
        if (name.isEmpty() || name.length() > RecipeService.NAME_MAX) {
            throw RecipeBotService.mistake(t.msg(MessageKey.RECIPE_BAD_NAME, locale, RecipeService.NAME_MAX));
        }
        long userId = update.getTelegramUser().getId();
        RecipeVersion version = recipes.start(userId, name);
        dialog.go(user, UserStep.RECIPE_INGREDIENTS);
        return screens.ingredients(profiles.getOrCreate(userId), locale, version,
                t.msg(MessageKey.RECIPE_INGREDIENTS_ASK, locale)).send(update.getChatId());
    }
}
