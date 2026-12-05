package com.nutritrack.bot.recipe.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.recipe.RecipeService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** Buttons of the cookware list ({@code ckw:<action>[:<id>]}). */
@Component
public class CookwareCallbackHandler implements CallbackHandler {

    private final CookwareBotService screens;
    private final RecipeService recipes;
    private final UserProfileService profiles;
    private final DialogSteps dialog;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public CookwareCallbackHandler(CookwareBotService screens, RecipeService recipes, UserProfileService profiles,
                                   DialogSteps dialog, DiaryTexts t, CountCaloriesBot bot) {
        this.screens = screens;
        this.recipes = recipes;
        this.profiles = profiles;
        this.dialog = dialog;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return CookwareBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        UserProfile profile = profiles.getOrCreate(userId);
        Locale locale = update.getLocale();
        switch (data.action()) {
            case CookwareBotService.LIST -> edit(update, screens.list(profile, locale, null));
            case CookwareBotService.ADD -> {
                dialog.go(user, UserStep.COOKWARE_INPUT);
                return Optional.of(Screen.text(t.msg(MessageKey.COOKWARE_ASK, locale)).send(update.getChatId()));
            }
            case CookwareBotService.DELETE -> data.idAsLong().ifPresent(id -> {
                recipes.deleteCookware(userId, id);
                edit(update, screens.list(profile, locale, null));
            });
            default -> {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    private void edit(CustomUpdate update, Screen screen) {
        bot.execute(screen.edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId()));
    }
}
