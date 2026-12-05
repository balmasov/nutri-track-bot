-- Schema as it existed before Flyway (see README). On the existing production database Flyway
-- baselines at version 1 and skips this script; on a new database it creates the schema.
CREATE SCHEMA IF NOT EXISTS nutri_bot;

CREATE TABLE IF NOT EXISTS nutri_bot.users (
    id   BIGINT PRIMARY KEY,
    name VARCHAR(255),
    step VARCHAR(255)
);

CREATE TABLE IF NOT EXISTS nutri_bot.foods (
    id            BIGSERIAL PRIMARY KEY,
    state         VARCHAR(255),
    name          VARCHAR(255),
    raw_weight    BIGINT,
    cooked_weight BIGINT,
    user_id       BIGINT REFERENCES nutri_bot.users (id)
);
