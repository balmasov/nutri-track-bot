package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.core.CallbackData;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;

import java.util.ArrayList;
import java.util.List;

/** A bot screen: text and inline buttons, sent as a new message or edited into an existing one. */
public record Screen(String text, List<List<InlineKeyboardButton>> rows) {

    public static Screen text(String text) {
        return new Screen(text, List.of());
    }

    public SendMessage send(long chatId) {
        SendMessage message = new SendMessage();
        message.setChatId(chatId);
        message.setText(text);
        if (!rows.isEmpty()) {
            message.setReplyMarkup(new InlineKeyboardMarkup(rows));
        }
        return message;
    }

    public EditMessageText edit(long chatId, int messageId) {
        EditMessageText edit = new EditMessageText();
        edit.setChatId(chatId);
        edit.setMessageId(messageId);
        edit.setText(text);
        edit.setReplyMarkup(new InlineKeyboardMarkup(new ArrayList<>(rows)));
        return edit;
    }

    public static InlineKeyboardButton button(String text, CallbackData data) {
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText(text);
        button.setCallbackData(data.encode());
        return button;
    }

    /** Collects button rows. */
    public static final class Rows {
        private final List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        public Rows row(InlineKeyboardButton... buttons) {
            if (buttons.length > 0) {
                rows.add(List.of(buttons));
            }
            return this;
        }

        public Rows row(List<InlineKeyboardButton> buttons) {
            if (!buttons.isEmpty()) {
                rows.add(List.copyOf(buttons));
            }
            return this;
        }

        public List<List<InlineKeyboardButton>> build() {
            return List.copyOf(rows);
        }
    }
}
