SAVE_USER = INSERT INTO nutri_bot.users (id, name, step) VALUES (?, ?, ?);
UPDATE_USER = UPDATE nutri_bot.users SET name = ?, step = ? WHERE id = ?;
GET_USER = SELECT id, name, step FROM nutri_bot.users WHERE id = ?;
