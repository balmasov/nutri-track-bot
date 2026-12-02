package com.nutritrack.bot.service.step.impl.command;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import static com.nutritrack.bot.config.MessageKey.START_COMMAND_MSG;

@Component
public class StartCommandHandler implements CommandHandler {

    private final KeyboardService keyboardService;

    public StartCommandHandler(KeyboardService keyboardService) {
        this.keyboardService = keyboardService;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {

        return keyboardService.createCookingOrEatingKeyboard(update, START_COMMAND_MSG);
    }

    @Override
    public Command command() {
        return Command.START;
    }
}
