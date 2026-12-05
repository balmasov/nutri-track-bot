# Prompt 06 — Logging reminders, evening summary, weekly food report

> Prerequisites: prompts 01–03 merged. Read `docs/prompts/00-conventions.md` first.

## Goal
Help users keep logging (the strongest predictor of a useful food log) with opt-in, gentle reminders and a weekly report about **what they ate**. No body weight, no targets, no judgment.

## Requirements

### 1. Scheduler
- Use a persistent, cluster-safe scheduler on PostgreSQL (db-scheduler or Quartz JDBC store). Jobs must survive restarts and not double-fire.
- All outgoing messages from jobs go through the per-chat ordered executor (conventions) and a global send rate limiter (stay well under Telegram broadcast limits; make the limit configurable).
- Handle `403 Forbidden: bot was blocked by the user` by disabling that user's reminders.

### 2. Reminders (opt-in)
- `/reminders` settings: on/off; meal reminders at user-chosen local times (defaults offered: 12:30 lunch, 19:30 dinner); evening summary time (default 21:00); weekend nudges on/off.
- A meal reminder is **skipped** if the user already logged that meal today. Max 3 bot-initiated messages per day per user.
- Reminder message has one-tap buttons: **Repeat yesterday's <meal>**, **Recent**, **Snooze 30 min**, **Turn off**.
- Evening summary: today's totals and per-meal list, plus "Log dinner?" if dinner is empty. Neutral wording.
- No streaks, no "you broke your streak", no guilt messages.

### 3. Weekly food report
- Sent on the user's chosen day (default Sunday 18:00 local), opt-in, also available on demand via `/week`.
- Content (computed from `diary_entry` snapshots):
  - average daily kcal, protein, fat, carbs over logged days;
  - days logged and **days with ≥ 2 logged meals** (headline consistency metric);
  - top 5 most frequently logged foods/recipes; top 5 calorie sources;
  - recipes cooked this week (from prompt 04);
  - a PNG chart of daily kcal with stacked protein/fat/carbs (XChart or JFreeChart), sent with `sendPhoto`.
- No targets, no comparisons to "ideal", no weight.

### 4. Instrumentation
- Store daily aggregates per user (`user_day_stats(user_id, local_date, meals_logged, entries, kcal)`) maintained on diary changes; used by the report and by prompt 07's lite-mode trigger. Expose admin-only aggregate metrics (retention, % of active users with ≥2 meals/day) via an Actuator endpoint or a log line — no per-user data exported.

## Tests
- Unit: reminder skip logic, quiet hours, max-3-per-day cap, time-zone handling across DST changes, weekly aggregation.
- Integration: scheduled job fires once across two app instances (Testcontainers Postgres), blocked-user handling, chart generation produces a non-empty PNG.

## Acceptance criteria
- Reminders fire at the right local time across US time zones and DST, and never when the meal is already logged.
- `/week` returns the report text and chart within a few seconds for a user with 7 days of data.
