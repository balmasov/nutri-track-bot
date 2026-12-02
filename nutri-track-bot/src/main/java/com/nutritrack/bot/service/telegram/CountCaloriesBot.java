package com.nutritrack.bot.service.telegram;

import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

/**
 * Sends to Telegram. A 403 Forbidden answer (the user blocked the bot) is thrown as {@link BotBlockedException}
 * by implementations that talk to Telegram, other failures as {@link RuntimeException}.
 */
public interface CountCaloriesBot {

    Message execute(SendMessage message);

    /** Sends a picture (e.g. the weekly report chart). */
    Message execute(SendPhoto photo);

    /** Sends a file (e.g. a data export). */
    Message execute(SendDocument document);

    void execute(EditMessageText message);

    /** Answers an inline query ({@code @bot rice}); failures (e.g. an expired query) are thrown. */
    void execute(AnswerInlineQuery answer);

    /** Stops the button's loading indicator in the Telegram client; failures are not errors. */
    default void answerCallback(String callbackQueryId) {
    }
}
