package com.nutritrack.bot.food.bot;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Optional;

/** Buttons of the food search: {@code food:card:<foodId>} shows the food card. */
@Component
public class FoodCallbackHandler implements CallbackHandler {

    private final FoodBotService foodBot;
    private final UserProfileService profiles;

    public FoodCallbackHandler(FoodBotService foodBot, UserProfileService profiles) {
        this.foodBot = foodBot;
        this.profiles = profiles;
    }

    @Override
    public String feature() {
        return FoodBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        if (FoodBotService.ACTION_CARD.equals(data.action())) {
            return data.idAsLong().map(id -> foodBot.cardReply(update, id,
                    profiles.getOrCreate(update.getTelegramUser().getId()).displayUnit()));
        }
        return Optional.empty();
    }
}
