package com.nutritrack.bot.support;

import com.nutritrack.bot.service.telegram.BotBlockedException;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.telegram.telegrambots.meta.api.methods.AnswerInlineQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.send.SendPhoto;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Message;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Fake Telegram sender: records every outgoing message instead of calling the Bot API. Chats marked with
 * {@link #block(long)} answer like Telegram does for a user who blocked the bot (403).
 */
public class CapturingTelegramBot implements CountCaloriesBot {

    /** A sent photo with its bytes read out of the upload stream. */
    public record SentPhoto(String chatId, String caption, byte[] bytes) {
    }

    private final List<SendMessage> sent = new CopyOnWriteArrayList<>();
    private final List<EditMessageText> edited = new CopyOnWriteArrayList<>();
    private final List<SentPhoto> photos = new CopyOnWriteArrayList<>();
    private final List<AnswerInlineQuery> inlineAnswers = new CopyOnWriteArrayList<>();
    private final Set<String> blocked = ConcurrentHashMap.newKeySet();

    @Override
    public Message execute(SendMessage message) {
        failIfBlocked(message.getChatId());
        sent.add(message);
        Message result = new Message();
        result.setMessageId(sent.size());
        return result;
    }

    @Override
    public Message execute(SendPhoto photo) {
        failIfBlocked(photo.getChatId());
        byte[] bytes;
        try (InputStream in = photo.getPhoto().getNewMediaStream()) {
            bytes = in == null ? new byte[0] : in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        photos.add(new SentPhoto(photo.getChatId(), photo.getCaption(), bytes));
        Message result = new Message();
        result.setMessageId(10_000 + photos.size());
        return result;
    }

    @Override
    public void execute(EditMessageText message) {
        edited.add(message);
    }

    @Override
    public void execute(AnswerInlineQuery answer) {
        inlineAnswers.add(answer);
    }

    public void block(long chatId) {
        blocked.add(String.valueOf(chatId));
    }

    private void failIfBlocked(String chatId) {
        if (blocked.contains(chatId)) {
            throw new BotBlockedException(Long.parseLong(chatId),
                    "{\"ok\":false,\"error_code\":403,\"description\":\"Forbidden: bot was blocked by the user\"}", null);
        }
    }

    public List<SendMessage> sent() {
        return new ArrayList<>(sent);
    }

    public List<SendMessage> sentTo(long chatId) {
        return sent.stream().filter(m -> String.valueOf(chatId).equals(m.getChatId())).toList();
    }

    public List<EditMessageText> edited() {
        return new ArrayList<>(edited);
    }

    public List<SentPhoto> photos() {
        return new ArrayList<>(photos);
    }

    public List<AnswerInlineQuery> inlineAnswers() {
        return new ArrayList<>(inlineAnswers);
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
        photos.clear();
        inlineAnswers.clear();
    }
}
