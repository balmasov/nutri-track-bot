-- Every food query filters by user_id.
CREATE INDEX IF NOT EXISTS idx_foods_user_id ON nutri_bot.foods (user_id);
