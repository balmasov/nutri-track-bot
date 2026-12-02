package com.nutritrack.bot.lite;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.bot.MainMenuKeyboard;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Optional;

/**
 * The offer's buttons: {@code lite:on} switches lite mode on (the reply carries the main menu again, whose quick
 * row now lists energy-dense foods), {@code lite:no} dismisses the offer for good.
 */
@Component
public class LiteCallbackHandler implements CallbackHandler {

    private final LiteModeService lite;
    private final MainMenuKeyboard menu;
    private final DiaryTexts t;

    public LiteCallbackHandler(LiteModeService lite, MainMenuKeyboard menu, DiaryTexts t) {
        this.lite = lite;
        this.menu = menu;
        this.t = t;
    }

    @Override
    public String feature() {
        return LiteBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        switch (data.action()) {
            case LiteBotService.ON -> {
                lite.accept(userId);
                SendMessage message = Screen.text(t.msg(MessageKey.LITE_ON, update.getLocale())).send(update.getChatId());
                message.setReplyMarkup(menu.mainMenu(userId, update.getLocale()));
                return Optional.of(message);
            }
            case LiteBotService.NO -> {
                lite.dismiss(userId);
                return Optional.of(Screen.text(t.msg(MessageKey.LITE_DISMISSED, update.getLocale())).send(update.getChatId()));
            }
            default -> {
                return Optional.empty();
            }
        }
    }
}
