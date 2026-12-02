package com.nutritrack.bot.service.step.impl.command;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import static com.nutritrack.bot.config.MessageKey.HELP_MESSAGE;

@Component
public class HelpCommandHandler implements CommandHandler {

    private final KeyboardService keyboardService;

    public HelpCommandHandler(KeyboardService keyboardService) {
        this.keyboardService = keyboardService;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        //TODO add help message
        return keyboardService.createCookingOrEatingKeyboard(update, HELP_MESSAGE);
    }

    @Override
    public Command command() {
        return Command.HELP;
    }
}
