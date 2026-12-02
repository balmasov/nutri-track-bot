package com.nutritrack.bot.service.step.impl;

import com.nutritrack.bot.barcode.bot.BarcodeBotService;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DialogSteps;
import com.nutritrack.bot.diary.bot.DiaryBotService;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.bot.LogBotService;
import com.nutritrack.bot.diary.bot.MainMenuKeyboard;
import com.nutritrack.bot.diary.bot.RepeatBotService;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.lite.LiteBotService;
import com.nutritrack.bot.yields.bot.YieldBotService;
import com.nutritrack.bot.recipe.bot.RecipeBotService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import com.nutritrack.bot.service.step.StepState;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

import static com.nutritrack.bot.config.MessageKey.*;

/**
 * The main menu. Routes, in this order: a photo (or image document) of a barcode; a bare barcode; the menu buttons (Today, Log, Recent, Recipes,
 * Menu); "Preparing"/"Eating" from keyboards sent before recipes existed (new recipe / recipe list);
 * a recent-food button ({@code ↻ ...}); anything else is free text to log ("oatmeal 60 g", "+350").
 */
@Component
public class SteplessServiceImpl implements StepService, StepState {

    private final KeyboardService keyboardService;
    private final MessageService msgService;
    private final BarcodeBotService barcodeBot;
    private final MainMenuKeyboard menu;
    private final LogBotService log;
    private final DiaryBotService diaryBot;
    private final RepeatBotService repeatBot;
    private final DiaryService diary;
    private final UserProfileService profiles;
    private final RecipeBotService recipeBot;
    private final DialogSteps dialog;
    private final LiteBotService liteBot;
    private final YieldBotService yieldBot;

    public SteplessServiceImpl(KeyboardService keyboardService,
                               MessageService msgService, BarcodeBotService barcodeBot, MainMenuKeyboard menu,
                               LogBotService log, DiaryBotService diaryBot, RepeatBotService repeatBot,
                               DiaryService diary, UserProfileService profiles, RecipeBotService recipeBot,
                               DialogSteps dialog, LiteBotService liteBot, YieldBotService yieldBot) {
        this.liteBot = liteBot;
        this.yieldBot = yieldBot;
        this.keyboardService = keyboardService;
        this.msgService = msgService;
        this.barcodeBot = barcodeBot;
        this.menu = menu;
        this.log = log;
        this.diaryBot = diaryBot;
        this.repeatBot = repeatBot;
        this.diary = diary;
        this.profiles = profiles;
        this.recipeBot = recipeBot;
        this.dialog = dialog;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        String text = update.getUserMsg();
        if (BarcodeBotService.hasImage(update)) {
            // A photo is a barcode scan wherever the user is: dialog steps hand non-text messages to the main menu.
            return barcodeBot.photo(update).send(update.getChatId());
        }
        if (text == null) {
            // A legacy button pressed in the main menu.
            return keyboardService.createMainMenuKeyboard(update, MENU_MAIN);
        }
        long userId = update.getTelegramUser().getId();
        long chatId = update.getChatId();
        Locale locale = update.getLocale();

        // A bare 8/12/13-digit number in the main menu is a barcode (inside a dialog it is a weight).
        if (Gtin.looksLikeBarcode(text)) {
            return barcodeBot.typed(userId, locale, text).send(chatId);
        }

        Optional<MainMenuKeyboard.Button> button = menu.match(text, locale);
        if (button.isPresent()) {
            UserProfile profile = profiles.getOrCreate(userId);
            return switch (button.get()) {
                case TODAY -> liteBot.offerIfDue(userId, diaryBot.day(profile, locale, profile.today(diary.clock())), locale)
                        .send(chatId);
                case LOG -> keyboardService.createMainMenuKeyboard(update, LOG_HINT);
                case RECENT -> repeatBot.recent(profile, locale, profile.defaultMeal(diary.clock())).send(chatId);
                case RECIPES -> recipeBot.list(profile, locale, null).send(chatId);
                case BACK -> keyboardService.createMainMenuKeyboard(update, MENU_MAIN);
            };
        }

        if (msgService.getMessage(COOKING, locale).equalsIgnoreCase(text.strip())) {
            dialog.go(user, UserStep.RECIPE_NAMING);
            return Screen.text(msgService.getMessage(RECIPE_ASK_NAME, locale)).send(chatId);
        }
        if (msgService.getMessage(EATING, locale).equalsIgnoreCase(text.strip())) {
            return recipeBot.list(profiles.getOrCreate(userId), locale, null).send(chatId);
        }

        if (text.startsWith(MainMenuKeyboard.QUICK_PREFIX.strip())) {
            Optional<RepeatCandidate> quick = menu.quick(userId, text, locale);
            String typed = stripQuickPrefix(text);
            if (quick.isPresent()) {
                UserProfile profile = profiles.getOrCreate(userId);
                return diary.repeat(userId, quick.get().entryId(), profile.defaultMeal(diary.clock()))
                        .map(logged -> diaryBot.confirmation(profile, locale, logged).send(chatId))
                        .orElseGet(() -> log.fromText(userId, locale, typed).send(chatId));
            }
            text = typed;
        }
        // "70 g dry rice → cooked", "my rice ×2.8"
        Optional<Screen> yieldAnswer = yieldBot.fromText(userId, locale, text);
        if (yieldAnswer.isPresent()) {
            return yieldAnswer.get().send(chatId);
        }
        return log.fromText(userId, locale, text).send(chatId);
    }

    private static String stripQuickPrefix(String text) {
        return text.substring(MainMenuKeyboard.QUICK_PREFIX.strip().length()).strip();
    }

    @Override
    public UserStep step() {
        return UserStep.STEEPLES;
    }

}
