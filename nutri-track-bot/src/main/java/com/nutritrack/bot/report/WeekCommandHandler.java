package com.nutritrack.bot.report;

import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.repository.model.Command;
import com.nutritrack.bot.repository.model.User;
import com.nutritrack.bot.service.parser.dto.CustomUpdate;
import com.nutritrack.bot.service.step.CommandHandler;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;

/** {@code /week}: the weekly food report of the last 7 days on demand (text, then the chart). */
@Component
public class WeekCommandHandler implements CommandHandler {

    private final WeeklyReportService reports;
    private final UserProfileService profiles;

    public WeekCommandHandler(WeeklyReportService reports, UserProfileService profiles) {
        this.reports = reports;
        this.profiles = profiles;
    }

    @Override
    public Command command() {
        return Command.WEEK;
    }

    @Override
    public SendMessage handle(User user, CustomUpdate update) {
        reports.send(profiles.getOrCreate(update.getTelegramUser().getId()), update.getLocale(), update.getChatId());
        return null;
    }
}
