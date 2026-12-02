package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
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

    public TodayCommandHandler(DiaryBotService screens, DiaryService diary, UserProfileService profiles) {
        this.screens = screens;
        this.diary = diary;
        this.profiles = profiles;
    }

    @Override
    public Command command() {
        return Command.TODAY;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        UserProfile profile = profiles.getOrCreate(update.getTelegramUser().getId());
        return screens.day(profile, update.getLocale(), profile.today(diary.clock())).send(update.getChatId());
    }
}
