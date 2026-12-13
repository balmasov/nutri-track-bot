package com.nutritrack.bot.appapi;

import com.nutritrack.bot.appapi.packs.PackManifest;
import com.nutritrack.bot.appapi.packs.PackStore;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Duration;

/**
 * {@code /api/app/v1/packs}: the manifest and the pack files (offline data for the app).
 * <p>
 * A pack version never changes once it is published, so its file is served with a strong ETag (its
 * SHA-256), a one-year immutable cache lifetime and HTTP Range support (resumable downloads; Spring
 * answers {@code Range} requests on a {@link Resource} with 206). In production Caddy serves the same
 * files straight from the shared packs volume (see {@code deploy/Caddyfile}); this endpoint is what local
 * runs and tests use, and what answers if the web server is not in front.
 */
@RestController
@RequestMapping(AppApiWebConfig.API + "/packs")
public class AppPackController {

    static final String PATH = AppApiWebConfig.API + "/packs";

    private final PackStore store;

    public AppPackController(PackStore store) {
        this.store = store;
    }

    /** The current version of every pack. Short-lived in caches: it changes when a refresh publishes. */
    @GetMapping("/manifest")
    public ResponseEntity<PackManifest.PublicManifest> manifest() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(store.manifest().toPublic(PATH));
    }

    /** Only versions the manifest knows (current or still retained) are served: nothing is read from the request. */
    @GetMapping("/{name}/{version}.sqlite.gz")
    public ResponseEntity<Resource> pack(@PathVariable("name") String name, @PathVariable("version") String version) {
        PackManifest.Entry entry = store.manifest().find(name, version).orElseThrow(AppApiException::notFound);
        if (!store.exists(entry)) {
            throw AppApiException.notFound();
        }
        Path file = store.file(entry.name(), entry.version());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/gzip"))
                .eTag("\"" + entry.sha256() + "\"")
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .body(new FileSystemResource(file));
    }
}
