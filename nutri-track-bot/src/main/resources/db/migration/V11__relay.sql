-- App stage 4 (S4-01): the end-to-end-encrypted mailbox relay for coach and student (P2-DESIGN.md §3).
-- The server stores only random device ids, public keys, opaque padded ciphertext and dates. No names, no
-- diary data, no client addresses. (The design names this migration V10; V10 was already taken.)
--
-- Every row hangs off relay_device with ON DELETE CASCADE: "Turn off" (DELETE /devices/me) removes the device,
-- its mailbox, tokens, challenges and invites. relay_message.sender is not a foreign key: a message stays
-- deliverable after its sender turned off.

CREATE TABLE nutri_bot.relay_device (
    -- b32(first 16 bytes of BLAKE2b(signKey)), checked by the clients, not here (no BLAKE2b in the JDK)
    device_id    TEXT PRIMARY KEY CHECK (device_id ~ '^[A-Z2-7]{26}$'),
    sign_key     BYTEA       NOT NULL CHECK (octet_length(sign_key) = 32), -- Ed25519 public key
    box_key      BYTEA       NOT NULL CHECK (octet_length(box_key) = 32),  -- X25519 public key
    created_at   TIMESTAMPTZ NOT NULL,
    -- the day (UTC) the device was last active: a date only, never a time
    last_seen_on DATE        NOT NULL
);

-- Single-use login challenges (5 minutes).
CREATE TABLE nutri_bot.relay_challenge (
    nonce      BYTEA PRIMARY KEY,
    device_id  TEXT        NOT NULL REFERENCES nutri_bot.relay_device (device_id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX relay_challenge_device_idx ON nutri_bot.relay_challenge (device_id);
CREATE INDEX relay_challenge_expires_idx ON nutri_bot.relay_challenge (expires_at);

-- Bearer tokens (1 hour): only SHA-256 of the token is stored.
CREATE TABLE nutri_bot.relay_token (
    token_hash BYTEA PRIMARY KEY CHECK (octet_length(token_hash) = 32),
    device_id  TEXT        NOT NULL REFERENCES nutri_bot.relay_device (device_id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX relay_token_device_idx ON nutri_bot.relay_token (device_id);
CREATE INDEX relay_token_expires_idx ON nutri_bot.relay_token (expires_at);

-- Mailboxes: ciphertext until the recipient acks it (at most 30 days).
CREATE TABLE nutri_bot.relay_message (
    id         BIGSERIAL PRIMARY KEY,
    recipient  TEXT        NOT NULL REFERENCES nutri_bot.relay_device (device_id) ON DELETE CASCADE,
    sender     TEXT        NOT NULL,
    body       BYTEA       NOT NULL,
    size       INT         NOT NULL CHECK (size = octet_length(body)),
    created_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX relay_message_recipient_idx ON nutri_bot.relay_message (recipient, id);
CREATE INDEX relay_message_created_idx ON nutri_bot.relay_message (created_at);

-- Invites: inviteId = b64(SHA-256(T)); the payload is encrypted with a key derived from T, which the server
-- never sees. payload is NULL once the invite was used; the row stays until expires_at (then 410, not 404).
CREATE TABLE nutri_bot.relay_invite (
    invite_id       TEXT PRIMARY KEY CHECK (invite_id ~ '^[A-Za-z0-9_-]{43}$'),
    coach_device_id TEXT        NOT NULL REFERENCES nutri_bot.relay_device (device_id) ON DELETE CASCADE,
    payload         BYTEA,
    created_at      TIMESTAMPTZ NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    CHECK ((used_at IS NULL) = (payload IS NOT NULL))
);
CREATE INDEX relay_invite_coach_idx ON nutri_bot.relay_invite (coach_device_id);
CREATE INDEX relay_invite_expires_idx ON nutri_bot.relay_invite (expires_at);
