package com.nutritrack.bot.service.telegram.impl;

import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

/** Used with {@code bot.mode=none}: nothing is sent to Telegram, outgoing messages are only logged. */
public class LoggingCountCaloriesBot implements CountCaloriesBot {

    private static final Logger logger = LoggerFactory.getLogger(LoggingCountCaloriesBot.class);

    @Override
    public Message execute(SendMessage message) {
        logger.info("[bot.mode=none] would send to chat {}: {}", message.getChatId(), message.getText());
        return null;
    }

    @Override
    public Message execute(SendPhoto photo) {
        logger.info("[bot.mode=none] would send a photo to chat {}: {}", photo.getChatId(), photo.getCaption());
        return null;
    }

    @Override
    public Message execute(SendDocument document) {
        logger.info("[bot.mode=none] would send document {} to chat {}: {}", document.getDocument().getMediaName(),
                document.getChatId(), document.getCaption());
        return null;
    }

    @Override
    public void execute(AnswerInlineQuery answer) {
        logger.info("[bot.mode=none] would answer inline query {} with {} results",
                answer.getInlineQueryId(), answer.getResults().size());
    }

    @Override
    public void execute(EditMessageText message) {
        logger.info("[bot.mode=none] would edit message {} in chat {}: {}",
                message.getMessageId(), message.getChatId(), message.getText());
    }
}
