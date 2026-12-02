package com.nutritrack.bot.core;

import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;

import java.util.Optional;

/** Extracts the chat and user ids of a raw Telegram {@link Update}, whatever its type. */
public final class UpdateKeys {

    private UpdateKeys() {
    }

    public static Optional<Long> userId(Update update) {
        return Optional.ofNullable(from(update)).map(User::getId);
    }

    public static Optional<Long> chatId(Update update) {
        Message message = message(update);
        if (message != null && message.getChatId() != null) {
            return Optional.of(message.getChatId());
        }
        if (update.hasCallbackQuery() && update.getCallbackQuery().getMessage() != null) {
            return Optional.ofNullable(update.getCallbackQuery().getMessage().getChatId());
        }
        return Optional.empty();
    }

    /** Key used to order processing: the chat id, else the user id, else 0. */
    public static long orderingKey(Update update) {
        return chatId(update).or(() -> userId(update)).orElse(0L);
    }

    private static Message message(Update update) {
        if (update.hasMessage()) {
            return update.getMessage();
        }
        if (update.hasEditedMessage()) {
            return update.getEditedMessage();
        }
        return null;
    }

    private static User from(Update update) {
        if (update.hasMessage()) {
            return update.getMessage().getFrom();
        }
        if (update.hasEditedMessage()) {
            return update.getEditedMessage().getFrom();
        }
        if (update.hasCallbackQuery()) {
            return update.getCallbackQuery().getFrom();
        }
        if (update.hasInlineQuery()) {
            return update.getInlineQuery().getFrom();
        }
        if (update.hasChosenInlineQuery()) {
            return update.getChosenInlineQuery().getFrom();
        }
        return null;
    }
}
