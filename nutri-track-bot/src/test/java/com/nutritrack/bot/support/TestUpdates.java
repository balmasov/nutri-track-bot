package com.nutritrack.bot.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Document;
import org.telegram.telegrambots.meta.api.objects.PhotoSize;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.inlinequery.InlineQuery;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Builds Telegram updates as the Bot API would deliver them. */
public final class TestUpdates {

    public static final long USER_ID = 1984L;
    public static final String USER_NAME = "Yesenin";

    private static final AtomicInteger UPDATE_IDS = new AtomicInteger(1000);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TestUpdates() {
    }

    /** Text message from {@link #USER_ID} in English; texts starting with "/" are bot commands. */
    public static Update text(String text) {
        return text(USER_ID, text, "en");
    }

    public static Update text(long userId, String text, String languageCode) {
        Message message = new Message();
        message.setMessageId(UPDATE_IDS.incrementAndGet());
        message.setFrom(user(userId, languageCode));
        message.setChat(chat(userId));
        message.setDate((int) (System.currentTimeMillis() / 1000));
        message.setText(text);
        if (text.startsWith("/")) {
            int length = text.contains(" ") ? text.indexOf(' ') : text.length();
            MessageEntity entity = new MessageEntity();
            entity.setType("bot_command");
            entity.setOffset(0);
            entity.setLength(length);
            entity.setText(text.substring(0, length));
            message.setEntities(List.of(entity));
        }
        Update update = new Update();
        update.setUpdateId(UPDATE_IDS.incrementAndGet());
        update.setMessage(message);
        return update;
    }

    /**
     * A photo message as Telegram delivers it: several sizes of the same picture; the bot must download the
     * largest ({@code <fileId>}); the smaller ones get {@code <fileId>-s} / {@code -m}.
     */
    public static Update photo(long userId, String fileId, String languageCode) {
        Message message = message(userId, languageCode);
        message.setPhoto(List.of(photoSize(fileId + "-s", 90, 68), photoSize(fileId, 1280, 960),
                photoSize(fileId + "-m", 320, 240)));
        message.setCaption(null);
        return update(message);
    }

    /** An image sent as a file (uncompressed). */
    public static Update document(long userId, String fileId, String mimeType, String languageCode) {
        Message message = message(userId, languageCode);
        Document document = new Document();
        document.setFileId(fileId);
        document.setFileUniqueId("u-" + fileId);
        document.setFileName(fileId + ".png");
        document.setMimeType(mimeType);
        message.setDocument(document);
        return update(message);
    }

    private static PhotoSize photoSize(String fileId, int width, int height) {
        PhotoSize size = new PhotoSize();
        size.setFileId(fileId);
        size.setFileUniqueId("u-" + fileId);
        size.setWidth(width);
        size.setHeight(height);
        return size;
    }

    private static Message message(long userId, String languageCode) {
        Message message = new Message();
        message.setMessageId(UPDATE_IDS.incrementAndGet());
        message.setFrom(user(userId, languageCode));
        message.setChat(chat(userId));
        message.setDate((int) (System.currentTimeMillis() / 1000));
        return message;
    }

    private static Update update(Message message) {
        Update update = new Update();
        update.setUpdateId(UPDATE_IDS.incrementAndGet());
        update.setMessage(message);
        return update;
    }

    /** Inline keyboard button press by {@link #USER_ID} on bot message {@code messageId}. */
    public static Update callback(String data, int messageId) {
        return callback(USER_ID, data, messageId, "en");
    }

    public static Update callback(long userId, String data, int messageId, String languageCode) {
        Message botMessage = new Message();
        botMessage.setMessageId(messageId);
        botMessage.setChat(chat(userId));
        botMessage.setDate((int) (System.currentTimeMillis() / 1000));
        botMessage.setText("keyboard");

        CallbackQuery query = new CallbackQuery();
        query.setId(String.valueOf(UPDATE_IDS.incrementAndGet()));
        query.setFrom(user(userId, languageCode));
        query.setMessage(botMessage);
        query.setData(data);
        query.setChatInstance("ci-" + userId);

        Update update = new Update();
        update.setUpdateId(UPDATE_IDS.incrementAndGet());
        update.setCallbackQuery(query);
        return update;
    }

    /** Inline query {@code @bot <query>} typed by {@code userId} in some chat (inline queries carry no chat). */
    public static Update inlineQuery(long userId, String query, String languageCode) {
        InlineQuery inline = new InlineQuery();
        inline.setId(String.valueOf(UPDATE_IDS.incrementAndGet()));
        inline.setFrom(user(userId, languageCode));
        inline.setQuery(query);
        inline.setOffset("");
        inline.setChatType("sender");
        Update update = new Update();
        update.setUpdateId(UPDATE_IDS.incrementAndGet());
        update.setInlineQuery(inline);
        return update;
    }

    /** Deserializes {@code updates/text-message.json} (a real getUpdates payload) with the given text. */
    public static Update fromJsonFixture(String text) throws IOException {
        try (InputStream in = TestUpdates.class.getClassLoader().getResourceAsStream("updates/text-message.json")) {
            if (in == null) {
                throw new IOException("Fixture updates/text-message.json not found on the test classpath");
            }
            String json = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("%s", text);
            return MAPPER.readValue(json, Update.class);
        }
    }

    private static User user(long userId, String languageCode) {
        User user = new User();
        user.setId(userId);
        user.setFirstName("Pushkin");
        user.setUserName(USER_NAME);
        user.setIsBot(false);
        user.setLanguageCode(languageCode);
        return user;
    }

    private static Chat chat(long chatId) {
        Chat chat = new Chat();
        chat.setId(chatId);
        chat.setType("private");
        return chat;
    }
}
