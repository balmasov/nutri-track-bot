package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.lite.LiteBotService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /today}: the diary of the user's current day. */
@Component
public class TodayCommandHandler implements CommandHandler {

    private final DiaryBotService screens;
    private final DiaryService diary;
    private final UserProfileService profiles;
    private final LiteBotService lite;

    public TodayCommandHandler(DiaryBotService screens, DiaryService diary, UserProfileService profiles,
                               LiteBotService lite) {
        this.screens = screens;
        this.diary = diary;
        this.profiles = profiles;
        this.lite = lite;
    }

    @Override
    public Command command() {
        return Command.TODAY;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        UserProfile profile = profiles.getOrCreate(update.getTelegramUser().getId());
        // A lapsing user opening Today may get the one-time lite-mode offer below the day.
        return lite.offerIfDue(profile.userId(), screens.day(profile, update.getLocale(), profile.today(diary.clock())),
                update.getLocale()).send(update.getChatId());
    }
}
