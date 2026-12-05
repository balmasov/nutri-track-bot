package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.WeightInput;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;

/** The cooked weight (gross in the chosen cookware, or net): the version becomes ready; its card is shown. */
@Component
public class RecipeWeightStep implements StepService {

    private final RecipeService recipes;
    private final RecipeBotService screens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public RecipeWeightStep(RecipeService recipes, RecipeBotService screens, UserProfileService profiles,
                            DialogSteps dialog, DiaryTexts t) {
        this.recipes = recipes;
        this.screens = screens;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.RECIPE_WEIGHT;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        if (dialog.leavesDialog(update, locale) || recipes.current(userId).isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        UserProfile profile = profiles.getOrCreate(userId);
        double grams = WeightInput.grams(update.getUserMsg(), profile.displayUnit())
                .orElseThrow(() -> RecipeBotService.mistake(t.msg(MessageKey.RECIPE_WEIGHT_INVALID, locale, "1450")));
        Screen card = screens.finishCooking(profile, locale, grams, false);
        dialog.finish(user);
        return card.send(update.getChatId());
    }
}
