package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.WeightInput;
import com.nutritrack.bot.recipe.model.RecipeVersion;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/**
 * A new pot typed as "name weight" ("Big pot 1250 g"). From {@code /cookware} the list is shown again;
 * from the weighing of a recipe ({@link #fromRecipe()}) the new pot is chosen and the weighing continues.
 */
public abstract class CookwareInputStep implements StepService {

    static final int NAME_MAX = 40;

    private final RecipeService recipes;
    private final RecipeBotService recipeScreens;
    private final CookwareBotService screens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    protected CookwareInputStep(RecipeService recipes, RecipeBotService recipeScreens, CookwareBotService screens,
                                UserProfileService profiles, DialogSteps dialog, DiaryTexts t) {
        this.recipes = recipes;
        this.recipeScreens = recipeScreens;
        this.screens = screens;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    protected abstract boolean fromRecipe();

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        if (dialog.leavesDialog(update, locale)) {
            return dialog.finishAndRoute(user, update);
        }
        long userId = update.getTelegramUser().getId();
        UserProfile profile = profiles.getOrCreate(userId);
        WeightInput.Named pot = WeightInput.named(update.getUserMsg(), profile.displayUnit())
                .filter(p -> p.name().length() <= NAME_MAX)
                .orElseThrow(() -> RecipeBotService.mistake(t.msg(MessageKey.COOKWARE_INVALID, locale)));
        long id = recipes.addCookware(userId, pot.name(), pot.grams());
        String added = t.msg(MessageKey.COOKWARE_ADDED, locale, pot.name(), t.amount(pot.grams(), profile.displayUnit(), locale));
        Optional<RecipeVersion> current = fromRecipe() ? recipes.current(userId) : Optional.empty();
        if (current.isPresent()) {
            recipes.chooseCookware(userId, id);
            dialog.go(user, UserStep.RECIPE_WEIGHT);
            return recipeScreens.weighing(profile, locale, current.get(), added).send(update.getChatId());
        }
        dialog.finish(user);
        return screens.list(profile, locale, added).send(update.getChatId());
    }

    @Component
    public static class FromCommand extends CookwareInputStep {
        public FromCommand(RecipeService recipes, RecipeBotService recipeScreens, CookwareBotService screens,
                           UserProfileService profiles, DialogSteps dialog, DiaryTexts t) {
            super(recipes, recipeScreens, screens, profiles, dialog, t);
        }

        @Override
        protected boolean fromRecipe() {
            return false;
        }

        @Override
        public UserStep step() {
            return UserStep.COOKWARE_INPUT;
        }
    }

    @Component
    public static class FromRecipe extends CookwareInputStep {
        public FromRecipe(RecipeService recipes, RecipeBotService recipeScreens, CookwareBotService screens,
                          UserProfileService profiles, DialogSteps dialog, DiaryTexts t) {
            super(recipes, recipeScreens, screens, profiles, dialog, t);
        }

        @Override
        protected boolean fromRecipe() {
            return true;
        }

        @Override
        public UserStep step() {
            return UserStep.RECIPE_COOKWARE_INPUT;
        }
    }
}
