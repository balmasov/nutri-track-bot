package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeRepository;
import com.nutritrack.bot.recipe.WeightInput;
import com.nutritrack.bot.recipe.model.PortionMode;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** Log portion → "Cooked grams…" / "Raw-equivalent grams…": the typed amount is logged (or answered for a weight-only dish). */
@Component
public class RecipePortionStep implements StepService {

    private final RecipeRepository repository;
    private final RecipeBotService screens;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;

    public RecipePortionStep(RecipeRepository repository, RecipeBotService screens, UserProfileService profiles,
                             DialogSteps dialog, DiaryTexts t) {
        this.repository = repository;
        this.screens = screens;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
    }

    @Override
    public UserStep step() {
        return UserStep.RECIPE_PORTION;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        Locale locale = update.getLocale();
        long userId = update.getTelegramUser().getId();
        Optional<RecipeRepository.Pending> pending = repository.pending(userId)
                .filter(p -> p.portionRecipeId() != null && p.portionMode() != null);
        if (dialog.leavesDialog(update, locale) || pending.isEmpty()) {
            return dialog.finishAndRoute(user, update);
        }
        UserProfile profile = profiles.getOrCreate(userId);
        double grams = WeightInput.grams(update.getUserMsg(), profile.displayUnit())
                .orElseThrow(() -> RecipeBotService.mistake(t.msg(MessageKey.RECIPE_WEIGHT_INVALID, locale, "250")));
        dialog.finish(user);
        boolean raw = pending.get().portionMode() != PortionMode.COOKED;
        return screens.logTyped(profile, locale, pending.get().portionRecipeId(), grams, raw).send(update.getChatId());
    }
}
