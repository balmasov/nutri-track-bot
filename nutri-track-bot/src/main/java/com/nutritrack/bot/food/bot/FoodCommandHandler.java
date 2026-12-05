package com.nutritrack.bot.food.bot;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /food <query>} — search the food database. Does not change the user's step. */
@Component
public class FoodCommandHandler implements CommandHandler {

    private final FoodBotService foodBot;

    public FoodCommandHandler(FoodBotService foodBot) {
        this.foodBot = foodBot;
    }

    @Override
    public Command command() {
        return Command.FOOD;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        String text = update.getUserMsg() == null ? "" : update.getUserMsg().strip();
        String[] parts = text.split("\\s+", 2);
        String query = parts.length > 1 ? parts[1] : "";
        return foodBot.searchReply(update, update.getTelegramUser().getId(), query);
    }
}
