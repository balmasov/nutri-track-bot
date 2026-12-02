package com.nutritrack.bot.service.telegram;

/** Telegram answered 403 Forbidden for a chat: the user blocked the bot (or deleted their account). */
public class BotBlockedException extends RuntimeException {

    private final long chatId;

    public BotBlockedException(long chatId, String description, Throwable cause) {
        super("Telegram 403 for chat " + chatId + ": " + description, cause);
        this.chatId = chatId;
    }

    public long chatId() {
        return chatId;
    }
}
