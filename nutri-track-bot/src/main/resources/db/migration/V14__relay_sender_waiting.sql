-- App stage 4 (S4-01, re-check of the security review of #52): the bytes one sender has waiting in all mailboxes
-- are capped (RELAY_SENDER_WAITING_BYTES, per-item error sender_full), next to the daily quota. A send sums the
-- sender's waiting messages under the lock of relay_usage (V13), which every store takes, so the sum is exact;
-- this index makes the sum an index-only scan.
CREATE INDEX relay_message_sender_idx ON nutri_bot.relay_message (sender) INCLUDE (size);
