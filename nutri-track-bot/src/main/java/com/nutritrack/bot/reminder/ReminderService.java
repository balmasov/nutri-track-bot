package com.nutritrack.bot.reminder;

import com.nutritrack.bot.core.ChatOrderedExecutor;
import com.nutritrack.bot.diary.DiaryService;
import com.nutritrack.bot.diary.model.UserProfile;
import com.nutritrack.bot.diary.profile.UserProfileService;
import com.nutritrack.bot.lite.LiteBotService;
import com.nutritrack.bot.reminder.bot.ReminderBotService;
import com.nutritrack.bot.report.WeeklyAggregator;
import com.nutritrack.bot.report.WeeklyReportService;
import com.nutritrack.bot.service.telegram.BotBlockedException;
import com.nutritrack.bot.service.telegram.CountCaloriesBot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * Sends one due reminder, summary or weekly report to a user, if {@link ReminderPolicy} allows it. Must run on
 * the user's lane of {@link ChatOrderedExecutor} (the jobs make sure of it), so it is ordered with the user's
 * own updates. The send is recorded in {@code bot_message_log} first (daily cap, at most once per kind and day)
 * and the record is removed again if the send fails. Telegram 403 (bot blocked) switches the user's reminders off.
 */
@Service
public class ReminderService {

    public static final String SNOOZE_LOG_KIND = "snooze";

    private static final Logger logger = LoggerFactory.getLogger(ReminderService.class);

    private final ReminderRepository repository;
    private final UserProfileService profiles;
    private final ReminderBotService screens;
    private final WeeklyReportService reports;
    private final DiaryService diary;
    private final CountCaloriesBot bot;
    private final ReminderPolicy policy;
    private final LiteBotService lite;
    private final Clock clock;

    public ReminderService(ReminderRepository repository, UserProfileService profiles, ReminderBotService screens,
                           WeeklyReportService reports, DiaryService diary, CountCaloriesBot bot,
                           ReminderProperties properties, LiteBotService lite, Clock clock) {
        this.lite = lite;
        this.repository = repository;
        this.profiles = profiles;
        this.screens = screens;
        this.reports = reports;
        this.diary = diary;
        this.bot = bot;
        this.policy = properties.policy();
        this.clock = clock;
    }

    public enum Result {
        SENT,
        SKIPPED,
        BLOCKED
    }

    public record Fired(Result result, ReminderPolicy.Outcome outcome) {
    }

    /** The facts of the policy for a user at the current time. */
    public ReminderPolicy.Facts facts(long userId, ReminderKind kind, boolean snooze) {
        ReminderSettings settings = repository.get(userId);
        UserProfile profile = profiles.getOrCreate(userId);
        ZonedDateTime now = profile.now(clock);
        LocalDate today = now.toLocalDate();
        boolean mealLogged = kind.isMeal() && repository.mealLogged(userId, today, kind.meal());
        boolean somethingToShow = switch (kind) {
            case SUMMARY -> !diary.day(userId, today).isEmpty();
            case WEEKLY -> repository.daysLogged(userId, today.minusDays(WeeklyAggregator.DAYS - 1), today) > 0;
            default -> true;
        };
        return new ReminderPolicy.Facts(kind, snooze, now, settings, repository.sentCount(userId, today),
                !snooze && repository.sent(userId, today, kind.logKind()), mealLogged, somethingToShow);
    }

    /** Decides and, if allowed, sends. Never throws for a blocked bot; other send failures are rethrown. */
    public Fired fire(long userId, ReminderKind kind, boolean snooze) {
        ReminderPolicy.Facts facts = facts(userId, kind, snooze);
        ReminderPolicy.Outcome outcome = policy.decide(facts);
        if (outcome != ReminderPolicy.Outcome.SEND) {
            logger.debug("Reminder {} for user {} skipped: {}", kind, userId, outcome);
            return new Fired(Result.SKIPPED, outcome);
        }
        LocalDate today = facts.localNow().toLocalDate();
        String logKind = snooze ? SNOOZE_LOG_KIND : kind.logKind();
        if (!repository.recordSent(userId, today, logKind)) {
            return new Fired(Result.SKIPPED, ReminderPolicy.Outcome.SKIP_ALREADY_SENT);
        }
        try {
            send(userId, kind, today);
            logger.info("Sent {}{} to user {}", kind.logKind(), snooze ? " (snoozed)" : "", userId);
            return new Fired(Result.SENT, outcome);
        } catch (BotBlockedException e) {
            repository.deleteSent(userId, today, logKind);
            repository.markBlocked(userId);
            logger.info("User {} blocked the bot; reminders and weekly report switched off", userId);
            return new Fired(Result.BLOCKED, outcome);
        } catch (RuntimeException e) {
            repository.deleteSent(userId, today, logKind);
            throw e;
        }
    }

    private void send(long userId, ReminderKind kind, LocalDate today) {
        UserProfile profile = profiles.getOrCreate(userId);
        Locale locale = profiles.locale(userId);
        // Private chats: the chat id is the user id.
        switch (kind) {
            case WEEKLY -> reports.send(profile, locale, userId);
            // A lapsing user may get the one-time lite-mode offer with a reminder (no extra message).
            case SUMMARY -> bot.execute(lite.offerIfDue(userId, screens.summary(profile, locale, today), locale).send(userId));
            default -> bot.execute(lite.offerIfDue(userId, screens.mealReminder(profile, locale, kind), locale).send(userId));
        }
    }
}
