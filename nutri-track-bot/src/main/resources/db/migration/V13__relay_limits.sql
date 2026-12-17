-- App stage 4 (S4-01, security review of #52): limits on what the relay stores in total (P2-DESIGN.md §3.2, §3.4).
--
-- relay_usage: one row, the bytes of ciphertext waiting in all mailboxes. Kept by statement-level triggers on
-- relay_message (also for deletes cascaded from relay_device), so a send checks the global cap without summing the
-- table. A send locks this row, so the cap is exact.
--
-- relay_sender_day: bytes a device stored on one day (UTC), for the per-sender daily quota. Only the current day is
-- needed; the hourly cleanup deletes older days. Goes with the device (ON DELETE CASCADE).

CREATE TABLE nutri_bot.relay_usage (
    id          INT PRIMARY KEY CHECK (id = 1),
    total_bytes BIGINT NOT NULL CHECK (total_bytes >= 0)
);
INSERT INTO nutri_bot.relay_usage (id, total_bytes)
SELECT 1, coalesce(sum(size), 0) FROM nutri_bot.relay_message;

CREATE FUNCTION nutri_bot.relay_usage_added() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE nutri_bot.relay_usage SET total_bytes = total_bytes + (SELECT coalesce(sum(size), 0) FROM added_rows)
    WHERE id = 1;
    RETURN NULL;
END;
$$;

CREATE FUNCTION nutri_bot.relay_usage_removed() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE nutri_bot.relay_usage
    SET total_bytes = greatest(0, total_bytes - (SELECT coalesce(sum(size), 0) FROM removed_rows))
    WHERE id = 1;
    RETURN NULL;
END;
$$;

CREATE TRIGGER relay_message_usage_insert AFTER INSERT ON nutri_bot.relay_message
    REFERENCING NEW TABLE AS added_rows FOR EACH STATEMENT EXECUTE FUNCTION nutri_bot.relay_usage_added();
CREATE TRIGGER relay_message_usage_delete AFTER DELETE ON nutri_bot.relay_message
    REFERENCING OLD TABLE AS removed_rows FOR EACH STATEMENT EXECUTE FUNCTION nutri_bot.relay_usage_removed();

CREATE TABLE nutri_bot.relay_sender_day (
    device_id TEXT   NOT NULL REFERENCES nutri_bot.relay_device (device_id) ON DELETE CASCADE,
    day       DATE   NOT NULL,
    bytes     BIGINT NOT NULL CHECK (bytes >= 0),
    PRIMARY KEY (device_id, day)
);
CREATE INDEX relay_sender_day_day_idx ON nutri_bot.relay_sender_day (day);
