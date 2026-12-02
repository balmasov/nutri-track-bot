package com.nutritrack.bot.service.step.impl;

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

import static com.nutritrack.bot.config.MessageKey.*;

@Component
public class SteplessServiceImpl implements StepService, StepState {

    // StepFactory depends on all StepService beans, including this one, so it is resolved lazily.
    private final ObjectProvider<StepFactory> factory;
    private final KeyboardService keyboardService;
    private final MessageService msgService;
    private final FoodBotService foodBot;

    public SteplessServiceImpl(ObjectProvider<StepFactory> factory, KeyboardService keyboardService,
                               MessageService msgService, FoodBotService foodBot) {
        this.factory = factory;
        this.keyboardService = keyboardService;
        this.msgService = msgService;
        this.foodBot = foodBot;
    }

    @Override
    public SendMessage doStep(User user, CustomUpdate update) {

        // A bare 8/12/13-digit number in the main menu is a barcode (inside a dialog it is a weight).
        if (update.getCallbackQueryData() == null && Gtin.looksLikeBarcode(update.getUserMsg())) {
            return foodBot.barcodeReply(update, update.getUserMsg());
        }

        UserStep step = cookingOrEatingOrNull(update);

        return step == null
                ? keyboardService.createCookingOrEatingKeyboard(update, COOKING_OR_EATING)
                : factory.getObject().getService(step).doStep(user, update);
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
