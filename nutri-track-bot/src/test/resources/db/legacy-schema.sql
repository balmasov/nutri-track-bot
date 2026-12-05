-- The production database as it exists before the migration: created by hand from the README,
-- no Flyway history table, with existing user data.
CREATE SCHEMA IF NOT EXISTS nutri_bot;

CREATE TABLE IF NOT EXISTS nutri_bot.users (
    id BIGINT PRIMARY KEY,
    name VARCHAR(255),
    step VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS nutri_bot.foods (
    id BIGSERIAL PRIMARY KEY,
    state VARCHAR(255),
    name VARCHAR(255),
    raw_weight BIGINT,
    cooked_weight BIGINT,
    user_id BIGINT REFERENCES nutri_bot.users (id)
);

INSERT INTO nutri_bot.users (id, name, step) VALUES (555, 'legacy', 'steeples');
INSERT INTO nutri_bot.foods (state, name, raw_weight, cooked_weight, user_id)
VALUES ('COOKED', 'buckwheat', 100, 280, 555);
-- A user in the middle of "Preparing" (no cooked weight yet) and in a retired step.
INSERT INTO nutri_bot.users (id, name, step) VALUES (556, 'midway', 'eating_calculation');
INSERT INTO nutri_bot.foods (state, name, raw_weight, user_id) VALUES ('COOKING', 'soup', 300, 556);
