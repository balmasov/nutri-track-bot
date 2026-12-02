package com.nutritrack.bot.miniapp;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.service.message.MessageService;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.menubutton.MenuButtonWebApp;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.webapp.WebAppInfo;

import java.util.Locale;
import java.util.Optional;

/**
 * "Open app" buttons for the chat: the bot's menu button and an inline button (in /settings). Both exist only when
 * {@code MINIAPP_URL} is set; every chat flow works without them.
 */
@Component
public class MiniAppButtons {

    private final MiniAppProperties properties;
    private final MessageService messages;

    public MiniAppButtons(MiniAppProperties properties, MessageService messages) {
        this.properties = properties;
        this.messages = messages;
    }

    /** The menu button next to the input field (one text for all users; English). */
    public Optional<MenuButtonWebApp> menuButton() {
        if (!properties.configured()) {
            return Optional.empty();
        }
        return Optional.of(MenuButtonWebApp.builder()
                .text(messages.getMessage(MessageKey.MINIAPP_OPEN, Locale.ENGLISH))
                .webAppInfo(new WebAppInfo(properties.url().strip()))
                .build());
    }

    /** An inline {@code web_app} button (private chats only, which is where the bot's screens are). */
    public Optional<InlineKeyboardButton> inlineButton(Locale locale) {
        if (!properties.configured()) {
            return Optional.empty();
        }
        InlineKeyboardButton button = new InlineKeyboardButton();
        button.setText(messages.getMessage(MessageKey.MINIAPP_OPEN, locale));
        button.setWebApp(new WebAppInfo(properties.url().strip()));
        return Optional.of(button);
    }
}
