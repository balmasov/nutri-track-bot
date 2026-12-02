package com.nutritrack.bot.support;

import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fake Telegram sender: records every outgoing message instead of calling the Bot API. */
public class CapturingTelegramBot implements CountCaloriesBot {

    private final List<SendMessage> sent = new CopyOnWriteArrayList<>();
    private final List<EditMessageText> edited = new CopyOnWriteArrayList<>();

    @Override
    public Message execute(SendMessage message) {
        sent.add(message);
        Message result = new Message();
        result.setMessageId(sent.size());
        return result;
    }

    @Override
    public void execute(EditMessageText message) {
        edited.add(message);
    }

    public List<SendMessage> sent() {
        return new ArrayList<>(sent);
    }

    public List<EditMessageText> edited() {
        return new ArrayList<>(edited);
    }

    public SendMessage lastSent() {
        if (sent.isEmpty()) {
            throw new AssertionError("No message was sent");
        }
        return sent.get(sent.size() - 1);
    }

    public void clear() {
        sent.clear();
        edited.clear();
    }
}
