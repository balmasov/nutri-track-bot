-- Prompt 06: opt-in logging reminders, evening summary, weekly food report, daily aggregates.
-- user_id columns hold the Telegram user id (no FK to nutri_bot.users, see V4).

-- db-scheduler (https://github.com/kagkarlsson/db-scheduler) job table, PostgreSQL DDL of the library.
-- One row per scheduled task instance; instances survive restarts, and an instance is executed by exactly
-- one application instance (rows are claimed with SELECT ... FOR UPDATE SKIP LOCKED / optimistic version).
CREATE TABLE nutri_bot.scheduled_tasks (
    task_name            TEXT                     NOT NULL,
    task_instance        TEXT                     NOT NULL,
    task_data            BYTEA,
    execution_time       TIMESTAMP WITH TIME ZONE NOT NULL,
    picked               BOOLEAN                  NOT NULL,
    picked_by            TEXT,
    last_success         TIMESTAMP WITH TIME ZONE,
    last_failure         TIMESTAMP WITH TIME ZONE,
    consecutive_failures INT,
    last_heartbeat       TIMESTAMP WITH TIME ZONE,
    version              BIGINT                   NOT NULL,
    priority             SMALLINT,
    PRIMARY KEY (task_name, task_instance)
);
CREATE INDEX execution_time_idx ON nutri_bot.scheduled_tasks (execution_time);
CREATE INDEX last_heartbeat_idx ON nutri_bot.scheduled_tasks (last_heartbeat);
CREATE INDEX priority_execution_time_idx ON nutri_bot.scheduled_tasks (priority DESC, execution_time ASC);

-- /reminders settings. Times are local times in user_profile.tz; a NULL meal/summary time = that one is off.
-- enabled switches meal reminders and the evening summary; the weekly report has its own opt-in.
-- input_target: the reminder whose time is being typed ('b', 'l', 'd', 'e', 'w').
-- blocked_at: Telegram answered 403 (the user blocked the bot); everything was switched off then.
CREATE TABLE nutri_bot.reminder_settings (
    user_id        BIGINT PRIMARY KEY,
    enabled        BOOLEAN     NOT NULL DEFAULT false,
    breakfast_time TIME,
    lunch_time     TIME                 DEFAULT '12:30',
    dinner_time    TIME                 DEFAULT '19:30',
    summary_time   TIME                 DEFAULT '21:00',
    weekend_nudges BOOLEAN     NOT NULL DEFAULT true,
    weekly_enabled BOOLEAN     NOT NULL DEFAULT false,
    -- ISO day of week, 1 = Monday … 7 = Sunday
    weekly_day     SMALLINT    NOT NULL DEFAULT 7 CHECK (weekly_day BETWEEN 1 AND 7),
    weekly_time    TIME        NOT NULL DEFAULT '18:00',
    input_target   VARCHAR(1),
    blocked_at     TIMESTAMPTZ,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Bot-initiated messages (reminders, summaries, weekly reports) per user and local day: the daily cap
-- counts them, and a scheduled kind is sent at most once per local day (also if a job were ever re-run).
CREATE TABLE nutri_bot.bot_message_log (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT      NOT NULL,
    local_date DATE        NOT NULL,
    kind       VARCHAR(16) NOT NULL,
    sent_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_bot_message_log_once ON nutri_bot.bot_message_log (user_id, local_date, kind)
    WHERE kind NOT LIKE 'snooze%';
CREATE INDEX idx_bot_message_log_day ON nutri_bot.bot_message_log (user_id, local_date);

-- Daily aggregates per user (instrumentation; the weekly report; prompt 07's lite-mode trigger).
-- A row exists while the day has at least one live entry. Maintained by the trigger below in the same
-- transaction as every change of diary_entry (log, repeat, copy, edit of amount/meal, undo, delete),
-- whichever code path makes it.
CREATE TABLE nutri_bot.user_day_stats (
    user_id      BIGINT      NOT NULL,
    local_date   DATE        NOT NULL,
    -- distinct meals (breakfast, lunch, dinner, snack) with at least one entry
    meals_logged SMALLINT    NOT NULL,
    entries      INT         NOT NULL,
    -- sum of the entries' kcal snapshots (NULL if none has kcal)
    kcal         NUMERIC,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, local_date)
);
CREATE INDEX idx_user_day_stats_date ON nutri_bot.user_day_stats (local_date);

CREATE FUNCTION nutri_bot.refresh_user_day_stats(p_user BIGINT, p_date DATE) RETURNS void AS
$$
BEGIN
    -- Serializes recomputation per user, so concurrent transactions cannot overwrite each other's result.
    PERFORM pg_advisory_xact_lock(p_user);
    INSERT INTO nutri_bot.user_day_stats (user_id, local_date, meals_logged, entries, kcal, updated_at)
    SELECT p_user, p_date, count(DISTINCT meal), count(*), sum(kcal), now()
    FROM nutri_bot.diary_entry
    WHERE user_id = p_user AND local_date = p_date AND deleted_at IS NULL
    HAVING count(*) > 0
    ON CONFLICT (user_id, local_date) DO UPDATE
        SET meals_logged = EXCLUDED.meals_logged, entries = EXCLUDED.entries, kcal = EXCLUDED.kcal,
            updated_at = now();
    IF NOT FOUND THEN
        DELETE FROM nutri_bot.user_day_stats WHERE user_id = p_user AND local_date = p_date;
    END IF;
END
$$ LANGUAGE plpgsql;

CREATE FUNCTION nutri_bot.diary_entry_day_stats() RETURNS trigger AS
$$
BEGIN
    IF TG_OP IN ('UPDATE', 'DELETE') THEN
        PERFORM nutri_bot.refresh_user_day_stats(OLD.user_id, OLD.local_date);
    END IF;
    IF TG_OP = 'INSERT'
        OR (TG_OP = 'UPDATE' AND (NEW.user_id <> OLD.user_id OR NEW.local_date <> OLD.local_date)) THEN
        PERFORM nutri_bot.refresh_user_day_stats(NEW.user_id, NEW.local_date);
    END IF;
    RETURN NULL;
END
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_diary_entry_day_stats
    AFTER INSERT OR DELETE OR UPDATE OF user_id, local_date, meal, kcal, deleted_at ON nutri_bot.diary_entry
    FOR EACH ROW EXECUTE FUNCTION nutri_bot.diary_entry_day_stats();

-- Existing diaries.
INSERT INTO nutri_bot.user_day_stats (user_id, local_date, meals_logged, entries, kcal)
SELECT user_id, local_date, count(DISTINCT meal), count(*), sum(kcal)
FROM nutri_bot.diary_entry
WHERE deleted_at IS NULL
GROUP BY user_id, local_date;

-- The language of the user's Telegram client at the last update: bot-initiated messages have no update to
-- take it from (lang, the manual override, still wins).
ALTER TABLE nutri_bot.user_profile ADD COLUMN telegram_lang VARCHAR(8);
