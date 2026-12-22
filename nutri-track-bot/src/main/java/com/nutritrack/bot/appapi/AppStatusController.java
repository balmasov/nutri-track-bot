package com.nutritrack.bot.appapi;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * {@code GET /api/app/v1/status}: which app versions the server supports. Asks for nothing: no app key (an app with
 * an outdated key must still learn that it has to be updated), and the app does not say which version it is; it
 * compares the numbers itself.
 */
@RestController
public class AppStatusController {

    static final String PATH = AppApiWebConfig.API + "/status";

    private final AppDto.Status status;

    public AppStatusController(AppStatusProperties properties) {
        this.status = new AppDto.Status(properties.minSupportedVersionCode(), properties.latestVersionCode(),
                properties.noticeKey());
    }

    /** Short-lived in caches, like the pack manifest: a changed minimum reaches the apps within minutes. */
    @GetMapping(PATH)
    public ResponseEntity<AppDto.Status> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()).body(status);
    }
}
