package com.nutritrack.bot.reminder;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.time.LocalTime;

/**
 * {@code reminders.*}: limits of bot-initiated messages.
 *
 * @param sendsPerSecond global rate of scheduled sends over all users (Telegram allows ~30 messages/s for
 *                       broadcasts; stay well below)
 * @param maxPerDay      bot-initiated messages per user and local day
 * @param quietStart     start of the quiet hours (local time of each user); equal to {@code quietEnd} = none
 * @param quietEnd       end of the quiet hours
 * @param maxLateness    a reminder delayed by more than this (downtime) is skipped
 * @param snooze         delay of "Snooze"
 */
@ConfigurationProperties(prefix = "reminders")
public record ReminderProperties(
        @DefaultValue("20") double sendsPerSecond,
        @DefaultValue("3") int maxPerDay,
        @DefaultValue("22:00") LocalTime quietStart,
        @DefaultValue("08:00") LocalTime quietEnd,
        @DefaultValue("30m") Duration maxLateness,
        @DefaultValue("30m") Duration snooze) {

    public ReminderPolicy policy() {
        return new ReminderPolicy(new QuietHours(quietStart, quietEnd), maxPerDay, maxLateness);
    }
}
