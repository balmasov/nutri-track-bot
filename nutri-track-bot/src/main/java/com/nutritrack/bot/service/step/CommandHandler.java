package com.nutritrack.bot.service.step;

import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

public interface CommandHandler {

    /** The command this handler serves; used by {@code CommandHandlerFactoryImpl} to build its lookup table. */
    Command command();

    SendMessage handle(User user, CustomUpdate update);
}
