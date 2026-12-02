package com.nutritrack.bot.export;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /export}: export the diary, recipes and products as CSV or XLSX (free forever). */
@Component
public class ExportCommandHandler implements CommandHandler {

    private final ExportBotService screens;

    public ExportCommandHandler(ExportBotService screens) {
        this.screens = screens;
    }

    @Override
    public Command command() {
        return Command.EXPORT;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        return screens.periods(update.getLocale()).send(update.getChatId());
    }
}
