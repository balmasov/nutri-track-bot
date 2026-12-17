package com.nutritrack.bot.appapi.relay;

import com.nutritrack.bot.appapi.AppApiException;
import com.nutritrack.bot.appapi.AppDto;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The mailbox relay (P2-DESIGN.md §3): registration, login by challenge, mailboxes and invites. The server only
 * checks signatures and stores what it is given; it cannot read a message or an invite. "Now" comes from the
 * injected {@link Clock}.
 */
@Service
public class RelayService {

    /** Largest message body, decoded: {@code 1024·k + 40} bytes of padded ciphertext, k ≤ 255. */
    public static final int MAX_MESSAGE_BYTES = 262_144;
    public static final int MAX_MESSAGES_PER_SEND = 50;
    public static final int MAX_ACK_IDS = 500;
    public static final int MAX_PAGE = 100;
    public static final int DEFAULT_PAGE = 50;
    public static final int MAX_INVITE_PAYLOAD_BYTES = 4096;
    public static final int NONCE_BYTES = 32;
    public static final int TOKEN_BYTES = 32;
    public static final int INSTALLATION_BYTES = 16;

    static final String REGISTER_CONTEXT = "nt-relay-register-v1\n";
    static final String AUTH_CONTEXT = "nt-relay-auth-v1\n";
    static final String AUTH_CONTEXT_V2 = "nt-relay-auth-v2\n";

    /** b64(SHA-256(T)): 32 bytes, 43 characters. */
    private static final Pattern INVITE_ID = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    private final RelayRepository repository;
    private final RelayProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public RelayService(RelayRepository repository, RelayProperties properties, TransactionTemplate transactions,
                        Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** What {@code POST /devices} did. */
    public enum Registration { CREATED, UNCHANGED }

    // ---- devices ------------------------------------------------------------------------------------

    public Registration register(RelayDto.RegisterRequest request) {
        String deviceId = deviceId(request.deviceId());
        byte[] signKey = key(request.signKey());
        byte[] boxKey = key(request.boxKey());
        byte[] sig = signature(request.sig());
        String signed = REGISTER_CONTEXT + deviceId + "\n" + request.signKey() + "\n" + request.boxKey();
        if (!RelayCrypto.verifyEd25519(signKey, signed, sig)) {
            throw error(HttpStatus.UNAUTHORIZED, "bad_signature");
        }
        Instant now = clock.instant();
        if (repository.insertDevice(deviceId, signKey, boxKey, now, today(now))) {
            return Registration.CREATED;
        }
        RelayRepository.StoredDevice existing = repository.findDevice(deviceId)
                .orElseThrow(() -> error(HttpStatus.CONFLICT, "device_conflict")); // deleted in between
        if (!java.util.Arrays.equals(existing.signKey(), signKey) || !java.util.Arrays.equals(existing.boxKey(), boxKey)) {
            throw error(HttpStatus.CONFLICT, "device_conflict");
        }
        repository.touch(deviceId, today(now));
        return Registration.UNCHANGED;
    }

    public RelayDto.Device device(String deviceId) {
        if (!RelayCrypto.isDeviceId(deviceId)) {
            throw error(HttpStatus.NOT_FOUND, "unknown_device");
        }
        RelayRepository.StoredDevice device = repository.findDevice(deviceId)
                .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "unknown_device"));
        return new RelayDto.Device(device.deviceId(), RelayCrypto.b64(device.signKey()), RelayCrypto.b64(device.boxKey()));
    }

    public void deleteDevice(String deviceId) {
        repository.deleteDevice(deviceId);
    }

    // ---- login --------------------------------------------------------------------------------------

    public RelayDto.Challenge challenge(RelayDto.ChallengeRequest request) {
        String deviceId = deviceId(request.deviceId());
        if (repository.findDevice(deviceId).isEmpty()) {
            throw error(HttpStatus.NOT_FOUND, "unknown_device");
        }
        byte[] nonce = RelayCrypto.randomBytes(NONCE_BYTES);
        Instant expiresAt = clock.instant().plus(properties.challengeLifetime());
        repository.insertChallenge(nonce, deviceId, expiresAt);
        return new RelayDto.Challenge(RelayCrypto.b64(nonce), expiresAt.toEpochMilli());
    }

    /**
     * Login (§3.2). The second format signs this installation's id and whether it claims the device:
     * {@code "nt-relay-auth-v2\n" + deviceId + "\n" + nonce + "\n" + installationId + "\n" + ("login" | "claim")}.
     * The first login with an installation id makes it the device's active installation; a login from another
     * installation is {@code 409 superseded}, unless it is a claim, which makes it the active one and ends the
     * other installation's sessions (its tokens go). The first format (no installation id) is accepted only while
     * no installation is active for the device, and changes nothing.
     */
    public RelayDto.Token token(RelayDto.TokenRequest request) {
        String deviceId = deviceId(request.deviceId());
        byte[] nonce = RelayCrypto.fromB64(request.nonce());
        byte[] sig = signature(request.sig());
        byte[] installation = request.installationId() == null ? null : installation(request.installationId());
        boolean claim = Boolean.TRUE.equals(request.claim());
        if (installation == null && claim) {
            throw badRequest();
        }
        if (nonce == null || nonce.length != NONCE_BYTES) {
            throw error(HttpStatus.UNAUTHORIZED, "bad_challenge");
        }
        Instant now = clock.instant();
        // the challenge is gone after this, whether the signature is right or not
        Optional<Instant> expiresAt = repository.takeChallenge(nonce, deviceId);
        if (expiresAt.isEmpty() || !expiresAt.get().isAfter(now)) {
            throw error(HttpStatus.UNAUTHORIZED, "bad_challenge");
        }
        RelayRepository.StoredDevice device = repository.findDevice(deviceId)
                .orElseThrow(() -> error(HttpStatus.UNAUTHORIZED, "bad_challenge"));
        String signed = installation == null
                ? AUTH_CONTEXT + deviceId + "\n" + request.nonce()
                : AUTH_CONTEXT_V2 + deviceId + "\n" + request.nonce() + "\n" + request.installationId() + "\n"
                + (claim ? "claim" : "login");
        if (!RelayCrypto.verifyEd25519(device.signKey(), signed, sig)) {
            throw error(HttpStatus.UNAUTHORIZED, "bad_signature");
        }
        return transactions.execute(status -> {
            RelayRepository.ActiveInstallation active = repository.lockInstallation(deviceId)
                    .orElseThrow(() -> error(HttpStatus.UNAUTHORIZED, "bad_challenge")); // deleted in between
            byte[] current = active.installationId();
            if (installation == null) {
                if (current != null) {
                    throw error(HttpStatus.CONFLICT, "superseded");
                }
            } else if (!java.util.Arrays.equals(current, installation)) {
                if (current != null && !claim) {
                    throw error(HttpStatus.CONFLICT, "superseded");
                }
                // a new active installation: whatever session another one had ends here
                repository.deleteTokens(deviceId);
                repository.setInstallation(deviceId, installation);
            }
            byte[] token = RelayCrypto.randomBytes(TOKEN_BYTES);
            Instant tokenExpiresAt = now.plus(properties.tokenLifetime());
            repository.insertToken(tokenHash(token), deviceId, tokenExpiresAt);
            repository.touch(deviceId, today(now));
            return new RelayDto.Token(RelayCrypto.b64(token), tokenExpiresAt.toEpochMilli());
        });
    }

    /**
     * The device a bearer token belongs to (and the day it was last active is set to today, at most one
     * write a day), or empty when the token is malformed, unknown or expired.
     */
    public Optional<String> authenticate(String token) {
        byte[] raw = RelayCrypto.fromB64(token);
        if (raw == null || raw.length != TOKEN_BYTES) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Optional<RelayRepository.StoredDevice> device = repository.deviceForToken(tokenHash(raw), now);
        device.ifPresent(found -> {
            LocalDate today = today(now);
            if (!today.equals(found.lastSeenOn())) {
                repository.touch(found.deviceId(), today);
            }
        });
        return device.map(RelayRepository.StoredDevice::deviceId);
    }

    /** Only the hash of a token is ever stored or looked up. */
    public static byte[] tokenHash(byte[] token) {
        return RelayCrypto.sha256(token);
    }

    // ---- mailboxes ----------------------------------------------------------------------------------

    public RelayDto.SendResponse send(String sender, RelayDto.SendRequest request) {
        List<RelayDto.OutgoingMessage> messages = request.messages();
        if (messages == null || messages.isEmpty() || messages.size() > MAX_MESSAGES_PER_SEND) {
            throw badRequest();
        }
        // validate the whole request before anything is stored
        List<byte[]> bodies = new ArrayList<>(messages.size());
        for (RelayDto.OutgoingMessage message : messages) {
            if (message == null || !RelayCrypto.isDeviceId(message.to())) {
                throw badRequest();
            }
            byte[] body = RelayCrypto.fromB64(message.body());
            if (body == null || body.length == 0) {
                throw badRequest();
            }
            bodies.add(body);
        }
        Instant now = clock.instant();
        List<RelayDto.SendResult> results = new ArrayList<>(messages.size());
        for (int i = 0; i < messages.size(); i++) {
            String to = messages.get(i).to();
            byte[] body = bodies.get(i);
            if (body.length > MAX_MESSAGE_BYTES) {
                results.add(RelayDto.SendResult.refused(to, "too_large"));
                continue;
            }
            results.add(transactions.execute(status -> store(sender, to, body, now)));
        }
        return new RelayDto.SendResponse(results);
    }

    private RelayDto.SendResult store(String sender, String to, byte[] body, Instant now) {
        if (!repository.lockMailbox(to)) {
            return RelayDto.SendResult.refused(to, "unknown_recipient");
        }
        if (!QuotaCheck.fits(repository.mailboxUsage(to), body.length, properties.mailboxMaxMessages(),
                properties.mailboxMaxSize().toBytes())) {
            return RelayDto.SendResult.refused(to, "mailbox_full");
        }
        return RelayDto.SendResult.stored(to, repository.insertMessage(to, sender, body, now));
    }

    public RelayDto.MessagePage messages(String recipient, Long after, Integer limit) {
        long from = after == null ? 0 : after;
        int size = limit == null ? DEFAULT_PAGE : limit;
        if (from < 0 || size < 1 || size > MAX_PAGE) {
            throw badRequest();
        }
        List<RelayRepository.StoredMessage> rows = repository.messages(recipient, from, size + 1);
        long maxBytes = properties.pageMaxSize().toBytes();
        List<RelayDto.Message> page = new ArrayList<>();
        long bytes = 0;
        boolean more = false;
        for (RelayRepository.StoredMessage row : rows) {
            if (page.size() == size || (!page.isEmpty() && bytes + row.body().length > maxBytes)) {
                more = true;
                break;
            }
            bytes += row.body().length;
            page.add(new RelayDto.Message(row.id(), row.sender(), RelayCrypto.b64(row.body()),
                    row.createdAt().toEpochMilli()));
        }
        return new RelayDto.MessagePage(page, more);
    }

    public RelayDto.AckResponse ack(String recipient, RelayDto.AckRequest request) {
        List<Long> ids = request.ids();
        if (ids == null || ids.size() > MAX_ACK_IDS || ids.contains(null)) {
            throw badRequest();
        }
        return new RelayDto.AckResponse(repository.ack(recipient, ids));
    }

    // ---- invites ------------------------------------------------------------------------------------

    public RelayDto.InviteCreated createInvite(String coach, RelayDto.CreateInviteRequest request) {
        if (!isInviteId(request.inviteId())) {
            throw badRequest();
        }
        byte[] payload = RelayCrypto.fromB64(request.payload());
        if (payload == null || payload.length == 0) {
            throw badRequest();
        }
        if (payload.length > MAX_INVITE_PAYLOAD_BYTES) {
            throw error(HttpStatus.BAD_REQUEST, "too_large");
        }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.inviteLifetime());
        if (!repository.insertInvite(request.inviteId(), coach, payload, now, expiresAt)) {
            throw error(HttpStatus.CONFLICT, "invite_exists");
        }
        return new RelayDto.InviteCreated(expiresAt.toEpochMilli());
    }

    public RelayDto.Invite invite(String inviteId) {
        RelayRepository.StoredInvite invite = findInvite(inviteId);
        if (invite.usedAt() != null || !invite.expiresAt().isAfter(clock.instant())) {
            throw gone();
        }
        return new RelayDto.Invite(RelayCrypto.b64(invite.payload()), invite.expiresAt().toEpochMilli());
    }

    public void useInvite(String inviteId) {
        if (!isInviteId(inviteId)) {
            throw unknownInvite();
        }
        if (repository.useInvite(inviteId, clock.instant()) == 0) {
            findInvite(inviteId); // 404 when there is none
            throw gone();
        }
    }

    public void cancelInvite(String coach, String inviteId) {
        if (!isInviteId(inviteId) || repository.deleteInvite(inviteId, coach) == 0) {
            throw unknownInvite();
        }
    }

    private RelayRepository.StoredInvite findInvite(String inviteId) {
        if (!isInviteId(inviteId)) {
            throw unknownInvite();
        }
        return repository.findInvite(inviteId).orElseThrow(RelayService::unknownInvite);
    }

    // ---- retention ----------------------------------------------------------------------------------

    public RelayRepository.CleanupCounts cleanup() {
        Instant now = clock.instant();
        return repository.cleanup(now, now.minus(properties.messageRetention()));
    }

    // ---- helpers ------------------------------------------------------------------------------------

    static boolean isInviteId(String value) {
        return value != null && INVITE_ID.matcher(value).matches();
    }

    private static LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, ZoneOffset.UTC);
    }

    private static String deviceId(String value) {
        if (!RelayCrypto.isDeviceId(value)) {
            throw badRequest();
        }
        return value;
    }

    private static byte[] key(String value) {
        byte[] key = RelayCrypto.fromB64(value);
        if (key == null || key.length != RelayCrypto.KEY_BYTES) {
            throw badRequest();
        }
        return key;
    }

    private static byte[] installation(String value) {
        byte[] id = RelayCrypto.fromB64(value);
        if (id == null || id.length != INSTALLATION_BYTES) {
            throw badRequest();
        }
        return id;
    }

    private static byte[] signature(String value) {
        byte[] sig = RelayCrypto.fromB64(value);
        if (sig == null || sig.length != RelayCrypto.SIGNATURE_BYTES) {
            throw badRequest();
        }
        return sig;
    }

    static AppApiException error(HttpStatus status, String code) {
        return new AppApiException(status, AppDto.Error.of(code));
    }

    static AppApiException badRequest() {
        return AppApiException.badRequest("bad_request");
    }

    private static AppApiException unknownInvite() {
        return error(HttpStatus.NOT_FOUND, "unknown_invite");
    }

    private static AppApiException gone() {
        return error(HttpStatus.GONE, "invite_gone");
    }
}
