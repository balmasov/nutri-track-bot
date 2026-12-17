package com.nutritrack.bot.appapi.relay;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * JSON of the relay (contract: {@code docs/api/app-relay-api.yaml}). Binary values are base64url without
 * padding; times are epoch milliseconds. Unknown request fields are ignored (the contract grows additively).
 */
public final class RelayDto {

    private RelayDto() {
    }

    public record RegisterRequest(String deviceId, String signKey, String boxKey, String sig) {
    }

    /** A registered device: its id and both public keys. */
    public record Device(String deviceId, String signKey, String boxKey) {
    }

    public record ChallengeRequest(String deviceId) {
    }

    public record Challenge(String nonce, long expiresAt) {
    }

    public record TokenRequest(String deviceId, String nonce, String sig) {
    }

    public record Token(String token, long expiresAt) {
    }

    public record SendRequest(List<OutgoingMessage> messages) {
    }

    public record OutgoingMessage(String to, String body) {
    }

    public record SendResponse(List<SendResult> results) {
    }

    /** Per message: {@code {to, id}} when stored, {@code {to, error}} when not. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SendResult(String to, Long id, String error) {

        static SendResult stored(String to, long id) {
            return new SendResult(to, id, null);
        }

        static SendResult refused(String to, String error) {
            return new SendResult(to, null, error);
        }
    }

    public record MessagePage(List<Message> messages, boolean more) {
    }

    /**
     * @param from       the sender's device id, as the server knows it (the receiver checks it against the
     *                   signed envelope)
     * @param receivedAt when the server stored it
     */
    public record Message(long id, String from, String body, long receivedAt) {
    }

    public record AckRequest(List<Long> ids) {
    }

    public record AckResponse(int deleted) {
    }

    public record CreateInviteRequest(String inviteId, String payload) {
    }

    public record InviteCreated(long expiresAt) {
    }

    public record Invite(String payload, long expiresAt) {
    }
}
