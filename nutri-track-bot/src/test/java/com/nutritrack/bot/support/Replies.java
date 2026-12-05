package com.nutritrack.bot.support;

import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.KeyboardButton;

import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Helpers to inspect keyboards attached to bot replies. */
public final class Replies {

    private Replies() {
    }

    public static List<String> replyKeyboardButtons(SendMessage message) {
        assertThat(message.getReplyMarkup()).isInstanceOf(ReplyKeyboardMarkup.class);
        return ((ReplyKeyboardMarkup) message.getReplyMarkup()).getKeyboard().stream()
                .flatMap(Collection::stream)
                .map(KeyboardButton::getText)
                .toList();
    }

    public static List<InlineKeyboardButton> inlineButtons(SendMessage message) {
        assertThat(message.getReplyMarkup()).isInstanceOf(InlineKeyboardMarkup.class);
        return ((InlineKeyboardMarkup) message.getReplyMarkup()).getKeyboard().stream()
                .flatMap(Collection::stream)
                .toList();
    }
}
