package com.nutritrack.bot.service.parser.impl;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.exception.UnknownMessageType;
import com.nutritrack.bot.exception.UpdateMessageException;
import com.nutritrack.bot.service.message.MessageService;
import com.nutritrack.bot.service.parser.UpdateParser;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.apache.commons.lang3.LocaleUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;

import static com.nutritrack.bot.config.MessageKey.UPDATE_MSG;

@Component
public class UpdateParserImpl implements UpdateParser {
    private final static Logger logger = LoggerFactory.getLogger(UpdateParserImpl.class);

    private final MessageService messageService;

    public UpdateParserImpl(MessageService messageService) {
        this.messageService = messageService;
    }

    @Override
    public CustomUpdate parse(Update update) {
        logger.info("Parsed Update: {}", update);

        return createCustomUpdate(update);
    }

    //TODO refactor needed
    private CustomUpdate createCustomUpdate(Update update) {

        if (update.hasMessage()) {
            return messageCustomUpdate(update);
        } else if (update.hasCallbackQuery()) {
            return callbackQueryCustomUpdate(update);
        } else if (update.hasEditedMessage()) {
            String message = messageService.getMessage(UPDATE_MSG, LocaleUtils.toLocale(update.getEditedMessage().getFrom().getLanguageCode()));
            CustomUpdate update1 = editedMessageCustomUpdate(update);
            throw new UpdateMessageException(update1, message);
        } else {
            logger.error("No Message Or CallbackQuery.\nUpdate: {}", update);
            throw new UnknownMessageType("Unknown Message Type");
        }
    }

    private CustomUpdate callbackQueryCustomUpdate(Update update) {
        return getCustomUpdate(
                update.getCallbackQuery().getFrom(),
                null,
                update.getCallbackQuery().getData(),
                update.getCallbackQuery().getMessage().getChatId(),
                update.getCallbackQuery().getFrom().getLanguageCode(),
                update);
    }

    private CustomUpdate messageCustomUpdate(Update update) {
        return getCustomUpdate(
                update.getMessage().getFrom(),
                update.getMessage().getText(),
                null,
                update.getMessage().getChatId(),
                update.getMessage().getFrom().getLanguageCode(),
                update);
    }

    private CustomUpdate editedMessageCustomUpdate(Update update) {
        return getCustomUpdate(
                update.getEditedMessage().getFrom(),
                update.getEditedMessage().getText(),
                null,
                update.getEditedMessage().getChatId(),
                update.getEditedMessage().getFrom().getLanguageCode(),
                update);
    }

    private static CustomUpdate getCustomUpdate(User user,
                                                String userMsg,
                                                String callbackQueryData,
                                                Long chatId,
                                                String locale,
                                                Update update) {
        return new CustomUpdate.Builder()
                .telegramUser(user)
                .userMsg(userMsg)
                .callbackQueryData(callbackQueryData)
                .chatId(chatId)
                .locale(locale)
                .build(update);
    }
}
