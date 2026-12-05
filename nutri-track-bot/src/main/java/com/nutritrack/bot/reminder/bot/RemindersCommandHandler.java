package com.nutritrack.bot.reminder.bot;

import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.reminder.ReminderRepository;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /reminders}: the reminder settings (opt-in). */
@Component
public class RemindersCommandHandler implements CommandHandler {

    private final ReminderBotService screens;
    private final ReminderRepository repository;
    private final UserProfileService profiles;

    public RemindersCommandHandler(ReminderBotService screens, ReminderRepository repository,
                                   UserProfileService profiles) {
        this.screens = screens;
        this.repository = repository;
        this.profiles = profiles;
    }

    @Override
    public Command command() {
        return Command.REMINDERS;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        long userId = update.getTelegramUser().getId();
        return screens.settings(repository.get(userId), profiles.getOrCreate(userId), update.getLocale())
                .send(update.getChatId());
    }
}
