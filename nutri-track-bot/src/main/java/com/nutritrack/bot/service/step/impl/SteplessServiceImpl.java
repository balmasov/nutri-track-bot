package com.nutritrack.bot.service.step.impl;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.bot.DiaryBotService;
import com.nutritrack.bot.diary.bot.LogBotService;
import com.nutritrack.bot.diary.bot.MainMenuKeyboard;
import com.nutritrack.bot.diary.bot.RepeatBotService;
import com.nutritrack.bot.diary.model.RepeatCandidate;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.food.bot.FoodBotService;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.repository.model.UserStep;
import com.nutritrack.bot.service.factory.StepFactory;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.StepService;
import com.nutritrack.bot.service.step.StepState;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

import static com.nutritrack.bot.config.MessageKey.*;

/**
 * The main menu. Routes, in this order: a bare barcode; the raw→cooked "Preparing"/"Eating" flows;
 * the menu buttons (Today, Log, Recent, Recipes, Menu); a recent-food button ({@code ↻ ...}); anything
 * else is free text to log ("oatmeal 60 g", "+350").
 */
@Component
public class SteplessServiceImpl implements StepService, StepState {

    // StepFactory depends on all StepService beans, including this one, so it is resolved lazily.
    private final ObjectProvider<StepFactory> factory;
    private final KeyboardService keyboardService;
    private final MessageService msgService;
    private final FoodBotService foodBot;
    private final MainMenuKeyboard menu;
    private final LogBotService log;
    private final DiaryBotService diaryBot;
    private final RepeatBotService repeatBot;
    private final DiaryService diary;
    private final UserProfileService profiles;

    public SteplessServiceImpl(ObjectProvider<StepFactory> factory, KeyboardService keyboardService,
                               MessageService msgService, FoodBotService foodBot, MainMenuKeyboard menu,
                               LogBotService log, DiaryBotService diaryBot, RepeatBotService repeatBot,
                               DiaryService diary, UserProfileService profiles) {
        this.factory = factory;
        this.keyboardService = keyboardService;
        this.msgService = msgService;
        this.foodBot = foodBot;
        this.menu = menu;
        this.log = log;
        this.diaryBot = diaryBot;
        this.repeatBot = repeatBot;
        this.diary = diary;
        this.profiles = profiles;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {
        String text = update.getUserMsg();
        if (text == null) {
            // A legacy button pressed in the main menu.
            return keyboardService.createMainMenuKeyboard(update, MENU_MAIN);
        }
        long userId = update.getTelegramUser().getId();
        long chatId = update.getChatId();
        Locale locale = update.getLocale();

        // A bare 8/12/13-digit number in the main menu is a barcode (inside a dialog it is a weight).
        if (Gtin.looksLikeBarcode(text)) {
            return foodBot.barcodeReply(update, text, profiles.getOrCreate(userId).displayUnit());
        }

        UserStep step = cookingOrEatingOrNull(update);
        if (step != null) {
            return factory.getObject().getService(step).doStep(user, update);
        }

        Optional<MainMenuKeyboard.Button> button = menu.match(text, locale);
        if (button.isPresent()) {
            UserProfile profile = profiles.getOrCreate(userId);
            return switch (button.get()) {
                case TODAY -> diaryBot.day(profile, locale, profile.today(diary.clock())).send(chatId);
                case LOG -> keyboardService.createMainMenuKeyboard(update, LOG_HINT);
                case RECENT -> repeatBot.recent(profile, locale, profile.defaultMeal(diary.clock())).send(chatId);
                case RECIPES -> {
                    SendMessage message = msgService.createSendMessage(update, RECIPES_INFO);
                    message.setReplyMarkup(menu.recipes(locale));
                    yield message;
                }
                case BACK -> keyboardService.createMainMenuKeyboard(update, MENU_MAIN);
            };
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
        return log.fromText(userId, locale, text).send(chatId);
    }

    private static String stripQuickPrefix(String text) {
        return text.substring(MainMenuKeyboard.QUICK_PREFIX.strip().length()).strip();
    }

    private UserStep cookingOrEatingOrNull(CustomUpdate update) {
        String userMsg = update.getUserMsg();

        String cooking = msgService.getMessage(COOKING, update.getLocale());
        String eating = msgService.getMessage(EATING, update.getLocale());

        if (cooking.equalsIgnoreCase(userMsg)) {
            return UserStep.COOKING;
        } else if (eating.equalsIgnoreCase(userMsg)) {
            return UserStep.EATING;
        }

        return null;
    }

    @Override
    public UserStep step() {
        return UserStep.STEEPLES;
    }

}
