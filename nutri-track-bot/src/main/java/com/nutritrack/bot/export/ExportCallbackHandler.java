package com.nutritrack.bot.export;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.bot.Screen;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/**
 * Buttons of {@code /export}: the screen is edited in place (period → format → "preparing…" → "sent"); the files
 * are sent as documents in between. Runs on the chat's lane, so the user's next update waits for the export.
 */
@Component
public class ExportCallbackHandler implements CallbackHandler {

    private final ExportBotService screens;
    private final UserProfileService profiles;
    private final CountCaloriesBot bot;

    public ExportCallbackHandler(ExportBotService screens, UserProfileService profiles, CountCaloriesBot bot) {
        this.screens = screens;
        this.profiles = profiles;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return ExportBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        Locale locale = update.getLocale();
        long chatId = update.getChatId();
        int messageId = update.getCallbackQuery().getMessage().getMessageId();
        if (ExportBotService.MENU.equals(data.action())) {
            bot.execute(screens.periods(locale).edit(chatId, messageId));
            return Optional.empty();
        }
        Optional<ExportPeriod> period = ExportPeriod.fromCode(data.id() == null ? "" : data.id());
        if (period.isEmpty()) {
            return Optional.empty();
        }
        if (ExportBotService.PERIOD.equals(data.action())) {
            bot.execute(screens.formats(period.get(), locale).edit(chatId, messageId));
            return Optional.empty();
        }
        Optional<ExportFormat> format = ExportFormat.fromCode(data.action());
        if (format.isEmpty()) {
            return Optional.empty();
        }
        bot.execute(screens.preparing(period.get(), format.get(), locale).edit(chatId, messageId));
        Screen done = screens.exportAndSend(profiles.getOrCreate(update.getTelegramUser().getId()), period.get(),
                format.get(), locale, chatId);
        bot.execute(done.edit(chatId, messageId));
        return Optional.empty();
    }
}
