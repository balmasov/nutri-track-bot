package com.nutritrack.bot.service.keyboard.impl;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.MainMenuKeyboard;
import com.nutritrack.bot.service.keyboard.KeyboardService;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

@Component
public class KeyboardServiceImpl implements KeyboardService {

    private final MessageService msgService;
    private final MainMenuKeyboard mainMenu;

    public KeyboardServiceImpl(MessageService msgService, MainMenuKeyboard mainMenu) {
        this.msgService = msgService;
        this.mainMenu = mainMenu;
    }

    @Override
    public SendMessage createMainMenuKeyboard(CustomUpdate update, MessageKey key, Object... args) {
        SendMessage message = msgService.createSendMessage(update, key, args);
        message.setReplyMarkup(mainMenu.mainMenu(update.getTelegramUser().getId(), update.getLocale()));
        return message;
    }
}
