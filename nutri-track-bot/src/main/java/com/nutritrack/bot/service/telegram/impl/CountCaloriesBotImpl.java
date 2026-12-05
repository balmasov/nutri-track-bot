package com.nutritrack.bot.service.telegram.impl;

import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import com.nutritrack.bot.service.telegram.BotBlockedException;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.bots.AbsSender;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

/** Sends bot replies through the Telegram Bot API using the injected {@link AbsSender}. */
public class CountCaloriesBotImpl implements CountCaloriesBot {

    private static final Logger logger = LoggerFactory.getLogger(CountCaloriesBotImpl.class);

    private final AbsSender sender;

    public CountCaloriesBotImpl(AbsSender sender) {
        this.sender = sender;
    }

    @Override
    public Message execute(SendMessage message) {
        Message sentMsg;

        try {
            sentMsg = sender.execute(message);
        } catch (TelegramApiRequestException e) {
            throw failure(message.getChatId(), e);
        } catch (Exception e) {
            String msg = "Failed while sending message to bot chat:\n" + e;
            throw new RuntimeException(msg, e);
        }
        return sentMsg;
    }

    @Override
    public Message execute(SendPhoto photo) {
        try {
            return sender.execute(photo);
        } catch (TelegramApiRequestException e) {
            throw failure(photo.getChatId(), e);
        } catch (Exception e) {
            throw new RuntimeException("Failed while sending a photo to bot chat:\n" + e, e);
        }
    }

    @Override
    public Message execute(SendDocument document) {
        try {
            return sender.execute(document);
        } catch (TelegramApiRequestException e) {
            throw failure(document.getChatId(), e);
        } catch (Exception e) {
            throw new RuntimeException("Failed while sending a document to bot chat:\n" + e, e);
        }
    }

    /** 403 Forbidden ("bot was blocked by the user", "user is deactivated") → {@link BotBlockedException}. */
    static RuntimeException failure(String chatId, TelegramApiRequestException e) {
        if (e.getErrorCode() != null && e.getErrorCode() == 403) {
            long id;
            try {
                id = Long.parseLong(chatId);
            } catch (NumberFormatException nfe) {
                id = 0;
            }
            return new BotBlockedException(id, e.getApiResponse(), e);
        }
        return new RuntimeException("Failed while sending message to bot chat:\n" + e, e);
    }

    @Override
    public void answerCallback(String callbackQueryId) {
        try {
            sender.execute(new AnswerCallbackQuery(callbackQueryId));
        } catch (Exception e) {
            // An expired query (older than ~15 s) cannot be answered; nothing to do.
            logger.debug("Could not answer callback query {}: {}", callbackQueryId, e.getMessage());
        }
    }

    @Override
    public void execute(AnswerInlineQuery answer) {
        try {
            sender.execute(answer);
        } catch (Exception e) {
            throw new RuntimeException("Failed to answer inline query " + answer.getInlineQueryId() + ":\n" + e, e);
        }
    }

    @Override
    public void execute(EditMessageText message) {
        try {
            sender.execute(message);
        } catch (TelegramApiRequestException e) {
            // Pressing a button that leaves a screen as it was (e.g. "−10 g" at the minimum) is not an error.
            if (e.getApiResponse() != null && e.getApiResponse().contains("message is not modified")) {
                return;
            }
            throw new RuntimeException(e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
