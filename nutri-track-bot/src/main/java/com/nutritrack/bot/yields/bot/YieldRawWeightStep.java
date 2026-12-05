package com.nutritrack.bot.yields.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.exception.WrongInputException;
import com.nutritrack.bot.food.rawcooked.UserYieldRepository;
import com.nutritrack.bot.food.rawcooked.YieldConversionService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.recipe.WeightInput;
import com.nutritrack.bot.recipe.bot.RecipeBotService;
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
 * "Weigh it once": the user types the raw weight; a single-ingredient recipe of the food starts with it and the
 * normal recipe dialog continues (water may be added, ✅ Done, weigh). Finishing it records the measured yield.
 */
@Component
public class YieldRawWeightStep implements StepService {

    private final YieldConversionService conversions;
    private final UserYieldRepository yields;
    private final RecipeService recipes;
    private final RecipeBotService recipeScreens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public YieldRawWeightStep(YieldConversionService conversions, UserYieldRepository yields, RecipeService recipes,
                              RecipeBotService recipeScreens, UserProfileService profiles, DialogSteps dialog,
                              DiaryTexts t) {
        this.conversions = conversions;
        this.yields = yields;
        this.recipes = recipes;
        this.recipeScreens = recipeScreens;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.YIELD_RAW_WEIGHT;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        Optional<YieldConversionService.Target> target = yields.pending(userId).flatMap(conversions::target);
        if (dialog.leavesDialog(update, locale) || target.isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        UserProfile profile = profiles.getOrCreate(userId);
        double grams = WeightInput.grams(update.getUserMsg(), profile.displayUnit())
                .orElseThrow(() -> new WrongInputException(t.msg(MessageKey.RECIPE_WEIGHT_INVALID, locale, "200 g").replace("%", "%%")));
        String name = recipeName(target.get());
        recipes.start(userId, name);
        recipes.addIngredient(userId, target.get().rawFoodId(), grams);
        RecipeVersion version = recipes.current(userId).orElseThrow();
        yields.clearPending(userId);
        dialog.go(user, UserStep.RECIPE_INGREDIENTS);
        return recipeScreens.ingredients(profile, locale, version,
                t.msg(MessageKey.YIELD_WEIGH_NOTE, locale, name)).send(update.getChatId());
    }

    /** "Buckwheat groats" of "Buckwheat groats, roasted, dry". */
    static String recipeName(YieldConversionService.Target target) {
        String name = YieldBotService.shortName(target.raw());
        String capitalized = name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        return capitalized.length() > RecipeService.NAME_MAX ? capitalized.substring(0, RecipeService.NAME_MAX) : capitalized;
    }
}
