package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/** Buttons of the logging flow ({@code log:<action>:<id>}); screens are edited in place. */
@Component
public class LogCallbackHandler implements CallbackHandler {

    private final LogBotService log;
    private final UserProfileService profiles;
    private final CountCaloriesBot bot;

    public LogCallbackHandler(LogBotService log, UserProfileService profiles, CountCaloriesBot bot) {
        this.log = log;
        this.profiles = profiles;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return LogBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        Locale locale = update.getLocale();
        if (LogBotService.NEW.equals(data.action())) {
            // From a food card: a new message, the card stays.
            return data.idAsLong().map(id -> log.fromCard(userId, locale, id).send(update.getChatId()));
        }
        Screen screen = switch (data.action()) {
            case LogBotService.PICK -> data.idAsLong().map(id -> log.picked(userId, locale, id)).orElse(null);
            case LogBotService.DRAFT -> Draft.decode(data.id())
                    .map(d -> log.draft(profiles.getOrCreate(userId), locale, d, log.canChangeFood(userId)))
                    .orElse(null);
            case LogBotService.ALTERNATIVES -> log.alternatives(userId, locale);
            case LogBotService.CONFIRM -> Draft.decode(data.id()).map(d -> log.confirm(userId, locale, d)).orElse(null);
            default -> null;
        };
        if (screen != null) {
            bot.execute(screen.edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId()));
        }
        return Optional.empty();
    }
}
