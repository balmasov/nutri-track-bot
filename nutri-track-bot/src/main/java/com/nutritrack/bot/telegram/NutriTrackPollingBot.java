package com.nutritrack.bot.telegram;

import com.nutritrack.bot.core.UpdateDispatcher;
import org.telegram.telegrambots.bots.DefaultBotOptions;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * Long-polling receiver. It only hands updates to {@link UpdateDispatcher}, which processes them on
 * per-chat ordered lanes and never throws, so the polling loop keeps running whatever happens.
 */
public class NutriTrackPollingBot extends TelegramLongPollingBot {

    private final String username;
    private final UpdateDispatcher dispatcher;

    public NutriTrackPollingBot(String token, String username, UpdateDispatcher dispatcher) {
        super(new DefaultBotOptions(), token);
        this.username = username;
        this.dispatcher = dispatcher;
    }

    @Override
    public void onUpdateReceived(Update update) {
        dispatcher.dispatch(update);
    }

    @Override
    public String getBotUsername() {
        return username;
    }
}
