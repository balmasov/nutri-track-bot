-- App stage 4 (S4-01, open question 38): one identity on two installations (P2-DESIGN.md §3.2 and §6).
-- Each installation of the app makes a random 16-byte installation id, kept on that installation only (never in
-- a backup) and signed into every login. The server keeps the installation that is active for a device: the
-- first login sets it, a login from another installation is 409 superseded unless it is a signed claim (sent once
-- by "restore with the phrase" or "Use it on this phone instead"). NULL: no login with an installation id yet.
ALTER TABLE nutri_bot.relay_device
    ADD COLUMN installation_id BYTEA CHECK (octet_length(installation_id) = 16);
