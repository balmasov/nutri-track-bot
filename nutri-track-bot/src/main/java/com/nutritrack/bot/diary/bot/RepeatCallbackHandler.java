package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.core.CallbackHandler;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

import java.util.Locale;
import java.util.Optional;

/**
 * Buttons of the Recent screen ({@code rep:<action>:<id>}). Logging sends a confirmation as a new
 * message so the list stays for the next tap.
 */
@Component
public class RepeatCallbackHandler implements CallbackHandler {

    private final RepeatBotService repeat;
    private final DiaryBotService screens;
    private final UserProfileService profiles;
    private final DiaryTexts t;
    private final CountCaloriesBot bot;

    public RepeatCallbackHandler(RepeatBotService repeat, DiaryBotService screens, UserProfileService profiles,
                                 DiaryTexts t, CountCaloriesBot bot) {
        this.repeat = repeat;
        this.screens = screens;
        this.profiles = profiles;
        this.t = t;
        this.bot = bot;
    }

    @Override
    public String feature() {
        return RepeatBotService.FEATURE;
    }

    @Override
    public Optional<SendMessage> handle(User user, CustomUpdate update, CallbackData data) {
        long userId = update.getTelegramUser().getId();
        UserProfile profile = profiles.getOrCreate(userId);
        Locale locale = update.getLocale();
        Optional<DiaryService.Logged> logged;
        switch (data.action()) {
            case RepeatBotService.LIST -> {
                Meal.fromCode(data.id()).ifPresent(meal -> bot.execute(repeat.recent(profile, locale, meal)
                        .edit(update.getChatId(), update.getCallbackQuery().getMessage().getMessageId())));
                return Optional.empty();
            }
            case RepeatBotService.ENTRY -> logged = CallbackIds.idAnd(data.id())
                    .flatMap(p -> Meal.fromCode(p.suffix()).flatMap(meal -> repeat.repeat(userId, p.id(), meal)));
            case RepeatBotService.YESTERDAY -> logged = Meal.fromCode(data.id()).flatMap(meal -> repeat.yesterday(userId, meal));
            case RepeatBotService.SAVED -> logged = CallbackIds.idAnd(data.id())
                    .flatMap(p -> Meal.fromCode(p.suffix()).flatMap(meal -> repeat.saved(userId, p.id(), meal)));
            default -> {
                return Optional.empty();
            }
        }
        Screen screen = logged.map(l -> screens.confirmation(profile, locale, l))
                .orElseGet(() -> Screen.text(t.msg(MessageKey.COPY_NOTHING, locale)));
        return Optional.of(screen.send(update.getChatId()));
    }
}
