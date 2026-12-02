package com.nutritrack.bot.service.telegram;

import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

public interface CountCaloriesBot {

    Message execute(SendMessage message);

    void execute(EditMessageText message);
}
