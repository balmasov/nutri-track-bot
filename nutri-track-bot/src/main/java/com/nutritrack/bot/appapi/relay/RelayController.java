package com.nutritrack.bot.appapi.relay;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The mailbox relay (contract: {@code docs/api/app-relay-api.yaml}). {@link RelayGuard} has authenticated every
 * endpoint that is not {@link RelayPublic}; the caller's device id is the request attribute {@link RelayGuard#DEVICE}.
 */
@RestController
@RequestMapping(value = RelayWebConfig.BASE, produces = MediaType.APPLICATION_JSON_VALUE)
public class RelayController {

    private final RelayService relay;

    public RelayController(RelayService relay) {
        this.relay = relay;
    }

    @RelayPublic
    @PostMapping("/devices")
    ResponseEntity<RelayDto.Device> register(@RequestAttribute(RelayGuard.CLIENT) String client,
                                             @RequestBody RelayDto.RegisterRequest request) {
        RelayService.Registration result = relay.register(request, client);
        return ResponseEntity.status(result == RelayService.Registration.CREATED ? HttpStatus.CREATED : HttpStatus.OK)
                .body(new RelayDto.Device(request.deviceId(), request.signKey(), request.boxKey()));
    }

    @RelayPublic
    @PostMapping("/auth/challenge")
    RelayDto.Challenge challenge(@RequestBody RelayDto.ChallengeRequest request) {
        return relay.challenge(request);
    }

    @RelayPublic
    @PostMapping("/auth/token")
    RelayDto.Token token(@RequestBody RelayDto.TokenRequest request) {
        return relay.token(request);
    }

    @GetMapping("/devices/{deviceId}")
    RelayDto.Device device(@PathVariable String deviceId) {
        return relay.device(deviceId);
    }

    @DeleteMapping("/devices/me")
    ResponseEntity<Void> turnOff(@RequestAttribute(RelayGuard.DEVICE) String device) {
        relay.deleteDevice(device);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/messages")
    RelayDto.SendResponse send(@RequestAttribute(RelayGuard.DEVICE) String device,
                               @RequestBody RelayDto.SendRequest request) {
        return relay.send(device, request);
    }

    @GetMapping("/messages")
    RelayDto.MessagePage messages(@RequestAttribute(RelayGuard.DEVICE) String device,
                                  @RequestParam(required = false) Long after,
                                  @RequestParam(required = false) Integer limit) {
        return relay.messages(device, after, limit);
    }

    @PostMapping("/messages/ack")
    RelayDto.AckResponse ack(@RequestAttribute(RelayGuard.DEVICE) String device,
                             @RequestBody RelayDto.AckRequest request) {
        return relay.ack(device, request);
    }

    @PostMapping("/invites")
    ResponseEntity<RelayDto.InviteCreated> createInvite(@RequestAttribute(RelayGuard.DEVICE) String device,
                                                        @RequestBody RelayDto.CreateInviteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(relay.createInvite(device, request));
    }

    @RelayPublic
    @GetMapping("/invites/{inviteId}")
    RelayDto.Invite invite(@PathVariable String inviteId) {
        return relay.invite(inviteId);
    }

    @PostMapping("/invites/{inviteId}/use")
    ResponseEntity<Void> useInvite(@RequestAttribute(RelayGuard.DEVICE) String device, @PathVariable String inviteId) {
        relay.useInvite(inviteId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/invites/{inviteId}")
    ResponseEntity<Void> cancelInvite(@RequestAttribute(RelayGuard.DEVICE) String device,
                                      @PathVariable String inviteId) {
        relay.cancelInvite(device, inviteId);
        return ResponseEntity.noContent().build();
    }
}
