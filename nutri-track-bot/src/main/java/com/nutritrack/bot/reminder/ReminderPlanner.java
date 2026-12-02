package com.nutritrack.bot.reminder;

import com.nutritrack.bot.diary.profile.UserProfileService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneId;

/** When a user's reminder runs next, from their current settings and time zone. */
@Component
public class ReminderPlanner {

    private final ReminderRepository repository;
    private final UserProfileService profiles;

    public ReminderPlanner(ReminderRepository repository, UserProfileService profiles) {
        this.repository = repository;
        this.profiles = profiles;
    }

    /** Next run strictly after {@code after}; null when that reminder is off (or the user blocked the bot). */
    public Instant next(long userId, ReminderKind kind, Instant after) {
        ReminderSettings settings = repository.get(userId);
        if (settings.blockedAt() != null) {
            return null;
        }
        ZoneId zone = profiles.getOrCreate(userId).zone();
        return ReminderTimes.next(kind, settings, zone, after);
    }
}
