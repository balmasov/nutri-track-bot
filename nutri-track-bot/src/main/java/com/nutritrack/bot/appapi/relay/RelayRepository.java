package com.nutritrack.bot.appapi.relay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/**
 * SQL of the relay tables ({@code V11__relay.sql}). Plain {@link JdbcTemplate}: values are stored exactly as
 * given (device ids are case-sensitive base32, invite ids base64url). Times come from the caller's clock.
 */
@Repository
public class RelayRepository {

    private final JdbcTemplate jdbc;

    public RelayRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record StoredDevice(String deviceId, byte[] signKey, byte[] boxKey, LocalDate lastSeenOn) {
    }

    public record StoredMessage(long id, String sender, byte[] body, Instant createdAt) {
    }

    public record StoredInvite(byte[] payload, Instant expiresAt, Instant usedAt) {
    }

    public record Usage(long messages, long bytes) {
    }

    /** The installation active for a device; {@code installationId} is null before the first such login. */
    public record ActiveInstallation(byte[] installationId) {
    }

    public record CleanupCounts(int devices, int messages, int invites, int tokens, int challenges, int senderDays) {
    }

    // ---- devices ------------------------------------------------------------------------------------

    /** @return true when the device was new, false when the id already existed (nothing changed then) */
    public boolean insertDevice(String deviceId, byte[] signKey, byte[] boxKey, Instant now, LocalDate today) {
        return jdbc.update("""
                INSERT INTO nutri_bot.relay_device (device_id, sign_key, box_key, created_at, last_seen_on)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT (device_id) DO NOTHING""",
                deviceId, signKey, boxKey, at(now), today) == 1;
    }

    public Optional<StoredDevice> findDevice(String deviceId) {
        return jdbc.query("""
                        SELECT device_id, sign_key, box_key, last_seen_on FROM nutri_bot.relay_device
                        WHERE device_id = ?""",
                (rs, row) -> new StoredDevice(rs.getString(1), rs.getBytes(2), rs.getBytes(3),
                        rs.getObject(4, LocalDate.class)),
                deviceId).stream().findFirst();
    }

    /** Sets the day of last activity; writes only when the day changed (at most once a day per device). */
    public void touch(String deviceId, LocalDate today) {
        jdbc.update("UPDATE nutri_bot.relay_device SET last_seen_on = ? WHERE device_id = ? AND last_seen_on <> ?",
                today, deviceId, today);
    }

    /** Deletes the device; its mailbox, tokens, challenges and invites go with it (ON DELETE CASCADE). */
    public int deleteDevice(String deviceId) {
        return jdbc.update("DELETE FROM nutri_bot.relay_device WHERE device_id = ?", deviceId);
    }

    /**
     * Locks the device row until the end of the transaction (two logins of one device are decided one after the
     * other) and returns its active installation; empty when there is no such device.
     */
    public Optional<ActiveInstallation> lockInstallation(String deviceId) {
        return jdbc.query("SELECT installation_id FROM nutri_bot.relay_device WHERE device_id = ? FOR NO KEY UPDATE",
                (rs, row) -> new ActiveInstallation(rs.getBytes(1)), deviceId).stream().findFirst();
    }

    public void setInstallation(String deviceId, byte[] installationId) {
        jdbc.update("UPDATE nutri_bot.relay_device SET installation_id = ? WHERE device_id = ?", installationId, deviceId);
    }

    /** Ends every session of the device: its tokens go (the next call of any installation is {@code 401}). */
    public int deleteTokens(String deviceId) {
        return jdbc.update("DELETE FROM nutri_bot.relay_token WHERE device_id = ?", deviceId);
    }

    // ---- challenges and tokens ----------------------------------------------------------------------

    public void insertChallenge(byte[] nonce, String deviceId, Instant expiresAt) {
        jdbc.update("INSERT INTO nutri_bot.relay_challenge (nonce, device_id, expires_at) VALUES (?, ?, ?)",
                nonce, deviceId, at(expiresAt));
    }

    /** Deletes the device's challenge (single use, whatever comes next) and returns when it expires(d). */
    public Optional<Instant> takeChallenge(byte[] nonce, String deviceId) {
        return jdbc.query("""
                        DELETE FROM nutri_bot.relay_challenge WHERE nonce = ? AND device_id = ?
                        RETURNING expires_at""",
                (rs, row) -> instant(rs, 1), nonce, deviceId).stream().findFirst();
    }

    public void insertToken(byte[] tokenHash, String deviceId, Instant expiresAt) {
        jdbc.update("INSERT INTO nutri_bot.relay_token (token_hash, device_id, expires_at) VALUES (?, ?, ?)",
                tokenHash, deviceId, at(expiresAt));
    }

    /** The device a valid token belongs to, with the day it was last seen. */
    public Optional<StoredDevice> deviceForToken(byte[] tokenHash, Instant now) {
        return jdbc.query("""
                        SELECT d.device_id, d.sign_key, d.box_key, d.last_seen_on
                        FROM nutri_bot.relay_token t JOIN nutri_bot.relay_device d ON d.device_id = t.device_id
                        WHERE t.token_hash = ? AND t.expires_at > ?""",
                (rs, row) -> new StoredDevice(rs.getString(1), rs.getBytes(2), rs.getBytes(3),
                        rs.getObject(4, LocalDate.class)),
                tokenHash, at(now)).stream().findFirst();
    }

    // ---- mailboxes ----------------------------------------------------------------------------------

    /**
     * Locks the recipient's device row until the end of the transaction, so concurrent sends to one mailbox
     * are counted against its quota one after the other.
     *
     * @return false when there is no such device
     */
    public boolean lockMailbox(String recipient) {
        return !jdbc.queryForList("SELECT 1 FROM nutri_bot.relay_device WHERE device_id = ? FOR NO KEY UPDATE",
                Integer.class, recipient).isEmpty();
    }

    public Usage mailboxUsage(String recipient) {
        return jdbc.queryForObject("""
                        SELECT count(*), coalesce(sum(size), 0) FROM nutri_bot.relay_message WHERE recipient = ?""",
                (rs, row) -> new Usage(rs.getLong(1), rs.getLong(2)), recipient);
    }

    /**
     * Locks the relay-wide usage row until the end of the transaction (sends are counted against the global cap
     * one after the other) and returns the bytes waiting in all mailboxes.
     */
    public long lockTotalUsage() {
        return jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage WHERE id = 1 FOR UPDATE", Long.class);
    }

    /** The bytes {@code sender} has waiting in all mailboxes (exact while {@link #lockTotalUsage} is held). */
    public long senderWaiting(String sender) {
        return jdbc.queryForObject("SELECT coalesce(sum(size), 0) FROM nutri_bot.relay_message WHERE sender = ?",
                Long.class, sender);
    }

    /** The bytes waiting in all mailboxes (kept by triggers on {@code relay_message}). */
    public long totalUsage() {
        return jdbc.queryForObject("SELECT total_bytes FROM nutri_bot.relay_usage WHERE id = 1", Long.class);
    }

    /**
     * Adds {@code bytes} to what {@code sender} stored on {@code day}, only if that stays within {@code max}.
     *
     * @return false when it would not (nothing changed then)
     */
    public boolean chargeSender(String sender, LocalDate day, long bytes, long max) {
        if (bytes > max) {
            return false;
        }
        return !jdbc.queryForList("""
                        INSERT INTO nutri_bot.relay_sender_day AS d (device_id, day, bytes) VALUES (?, ?, ?)
                        ON CONFLICT (device_id, day) DO UPDATE SET bytes = d.bytes + EXCLUDED.bytes
                        WHERE d.bytes + EXCLUDED.bytes <= ?
                        RETURNING bytes""",
                Long.class, sender, day, bytes, max).isEmpty();
    }

    public long insertMessage(String recipient, String sender, byte[] body, Instant now) {
        return jdbc.queryForObject("""
                        INSERT INTO nutri_bot.relay_message (recipient, sender, body, size, created_at)
                        VALUES (?, ?, ?, ?, ?) RETURNING id""",
                Long.class, recipient, sender, body, body.length, at(now));
    }

    /** Messages of the mailbox with an id above {@code after}, ascending, at most {@code limit}. */
    public List<StoredMessage> messages(String recipient, long after, int limit) {
        return jdbc.query("""
                        SELECT id, sender, body, created_at FROM nutri_bot.relay_message
                        WHERE recipient = ? AND id > ? ORDER BY id LIMIT ?""",
                (rs, row) -> new StoredMessage(rs.getLong(1), rs.getString(2), rs.getBytes(3), instant(rs, 4)),
                recipient, after, limit);
    }

    /** Deletes those of the ids that are in the recipient's own mailbox. */
    public int ack(String recipient, List<Long> ids) {
        if (ids.isEmpty()) {
            return 0;
        }
        return jdbc.update((Connection connection) -> {
            PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM nutri_bot.relay_message WHERE recipient = ? AND id = ANY (?)");
            Array array = connection.createArrayOf("bigint", ids.toArray());
            statement.setString(1, recipient);
            statement.setArray(2, array);
            return statement;
        });
    }

    // ---- invites ------------------------------------------------------------------------------------

    /** @return false when the invite id is taken (whatever the state of that invite) */
    public boolean insertInvite(String inviteId, String coach, byte[] payload, Instant now, Instant expiresAt) {
        return jdbc.update("""
                INSERT INTO nutri_bot.relay_invite (invite_id, coach_device_id, payload, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT (invite_id) DO NOTHING""",
                inviteId, coach, payload, at(now), at(expiresAt)) == 1;
    }

    public Optional<StoredInvite> findInvite(String inviteId) {
        return jdbc.query("SELECT payload, expires_at, used_at FROM nutri_bot.relay_invite WHERE invite_id = ?",
                (rs, row) -> new StoredInvite(rs.getBytes(1), instant(rs, 2), instant(rs, 3)),
                inviteId).stream().findFirst();
    }

    /** Marks an open invite used and drops its payload; 0 when it is unknown, used or expired. */
    public int useInvite(String inviteId, Instant now) {
        return jdbc.update("""
                UPDATE nutri_bot.relay_invite SET payload = NULL, used_at = ?
                WHERE invite_id = ? AND used_at IS NULL AND expires_at > ?""",
                at(now), inviteId, at(now));
    }

    public int deleteInvite(String inviteId, String coach) {
        return jdbc.update("DELETE FROM nutri_bot.relay_invite WHERE invite_id = ? AND coach_device_id = ?",
                inviteId, coach);
    }

    // ---- retention ----------------------------------------------------------------------------------

    /**
     * @param now                 expired invites (used or not), tokens and challenges go
     * @param messagesBefore      unacked messages stored before this go
     * @param seenBefore          devices last seen before this day go, with everything of theirs (cascade)
     * @param unusedCreatedBefore devices that never logged in (no active installation) and were registered before
     *                            this go too
     * @param today               per-sender counts of earlier days go
     */
    public CleanupCounts cleanup(Instant now, Instant messagesBefore, LocalDate seenBefore, Instant unusedCreatedBefore,
                                 LocalDate today) {
        int devices = jdbc.update("""
                DELETE FROM nutri_bot.relay_device
                WHERE last_seen_on < ? OR (installation_id IS NULL AND created_at < ?)""",
                seenBefore, at(unusedCreatedBefore));
        int messages = jdbc.update("DELETE FROM nutri_bot.relay_message WHERE created_at < ?", at(messagesBefore));
        int invites = jdbc.update("DELETE FROM nutri_bot.relay_invite WHERE expires_at <= ?", at(now));
        int tokens = jdbc.update("DELETE FROM nutri_bot.relay_token WHERE expires_at <= ?", at(now));
        int challenges = jdbc.update("DELETE FROM nutri_bot.relay_challenge WHERE expires_at <= ?", at(now));
        int senderDays = jdbc.update("DELETE FROM nutri_bot.relay_sender_day WHERE day < ?", today);
        return new CleanupCounts(devices, messages, invites, tokens, challenges, senderDays);
    }

    private static OffsetDateTime at(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
