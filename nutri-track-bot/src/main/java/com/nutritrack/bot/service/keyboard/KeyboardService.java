package com.nutritrack.bot.service.keyboard;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

public interface KeyboardService {

    /** A message with the main menu reply keyboard (Today, Log, Recent, Recipes and recent foods). */
    SendMessage createMainMenuKeyboard(CustomUpdate update, MessageKey key, Object... args);
}
