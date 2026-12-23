package com.nutritrack.bot.appapi.packs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Rebuilds the packs whose data changed and publishes them together.
 * <p>
 * A pack is rebuilt when the caller says its data was imported, when it was never built (or its file is
 * gone), or when its <i>fingerprint</i> — a cheap summary of its tables — differs from the one in the
 * manifest. A rebuilt pack with the same content digest as the published version is dropped: no new
 * version, nothing for the app to download. Publishing is all or nothing: every new pack is built and
 * verified first, then the files are moved into place and the manifest is switched once.
 */
@Service
public class PackService {

    private static final Logger logger = LoggerFactory.getLogger(PackService.class);

    /** Bump to rebuild every pack after a change of how packs are built. */
    static final int BUILD_FORMAT = 1;

    private final JdbcTemplate jdbc;
    private final PackBuilder builder;
    private final PackVerifier verifier;
    private final PackStore store;
    private final Clock clock;

    public PackService(JdbcTemplate jdbc, PackBuilder builder, PackVerifier verifier, PackStore store, Clock clock) {
        this.jdbc = jdbc;
        this.builder = builder;
        this.verifier = verifier;
        this.store = store;
        this.clock = clock;
    }

    /** A pack version published by a rebuild. */
    public record Published(String name, String version, long size) {
    }

    /**
     * @param dataImported   packs whose source data was imported since the last build
     * @param sourceReleases per pack: source dataset → the release file its data came from
     * @return the versions published now (empty when every pack is up to date)
     */
    public List<Published> rebuild(Set<PackName> dataImported, Map<PackName, Map<String, String>> sourceReleases) {
        PackManifest manifest = store.manifest();
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        store.clearTemp();

        List<BuiltPack> built = new ArrayList<>();
        Map<PackName, String> fingerprints = new EnumMap<>(PackName.class);
        boolean fingerprintChanged = false;
        try {
            for (PackName name : PackName.values()) {
                PackManifest.Entry current = manifest.current(name).filter(store::exists).orElse(null);
                String fingerprint = fingerprint(name);
                boolean upToDate = current != null && fingerprint.equals(current.fingerprint())
                        && !dataImported.contains(name);
                if (upToDate) {
                    continue;
                }
                if (!hasRows(name)) {
                    // After a restore, or with a source switched off: the apps must not replace a full pack with nothing.
                    logger.warn("Pack {} is not built: there are no products for it in the database", name.id());
                    continue;
                }
                fingerprints.put(name, fingerprint);
                fingerprintChanged |= current != null && !fingerprint.equals(current.fingerprint());
                Optional<BuiltPack> pack = builder.build(name, store.nextVersion(name, today), now,
                        sourceReleases.getOrDefault(name, Map.of()), current == null ? null : current.contentSha256());
                if (pack.isPresent()) {
                    built.add(pack.get());
                    verifier.verify(pack.get());
                }
            }
            if (built.isEmpty() && !fingerprintChanged) {
                // Nothing to publish, but a signing key that is new here still has to reach the manifest.
                store.signIfNeeded();
                return List.of();
            }
            store.publish(built, fingerprints, now);
        } catch (RuntimeException e) {
            built.forEach(pack -> PackStore.deleteQuietly(pack.file()));
            throw e;
        }
        List<Published> published = built.stream()
                .map(pack -> new Published(pack.name().id(), pack.version(), pack.size())).toList();
        if (!published.isEmpty()) {
            logger.info("Packs published: {}", published);
        }
        return published;
    }

    private boolean hasRows(PackName name) {
        return Boolean.TRUE.equals(jdbc.queryForObject(switch (name) {
            case GENERIC -> "SELECT EXISTS (SELECT 1 FROM nutri_bot.food"
                    + " WHERE source IN ('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds'))";
            case BRANDED -> "SELECT EXISTS (SELECT 1 FROM nutri_bot.food WHERE source = 'fdc_branded')";
            case OFF_US -> "SELECT EXISTS (SELECT 1 FROM nutri_bot.off_product)";
        }, Boolean.class));
    }

    /**
     * A cheap summary of the tables a pack is built from: it changes whenever an import touched them.
     * (It may also change when the data stayed the same; the content digest settles that.)
     */
    String fingerprint(PackName name) {
        String data = switch (name) {
            case GENERIC -> jdbc.queryForObject("""
                    SELECT concat_ws(':', count(*), count(*) FILTER (WHERE active),
                                     coalesce(extract(epoch FROM max(updated_at)), 0),
                                     (SELECT count(*) FROM nutri_bot.food_alias),
                                     (SELECT count(*) FROM nutri_bot.raw_cooked_pair),
                                     (SELECT count(*) FROM nutri_bot.brand_word))
                    FROM nutri_bot.food WHERE source IN ('fdc_foundation', 'fdc_sr_legacy', 'fdc_fndds')""", String.class);
            case BRANDED -> jdbc.queryForObject("""
                    SELECT concat_ws(':', count(*), count(*) FILTER (WHERE active),
                                     coalesce(extract(epoch FROM max(updated_at)), 0),
                                     (SELECT count(*) FROM nutri_bot.food_barcode))
                    FROM nutri_bot.food WHERE source = 'fdc_branded'""", String.class);
            case OFF_US -> jdbc.queryForObject("""
                    SELECT concat_ws(':', count(*), coalesce(extract(epoch FROM max(fetched_at)), 0))
                    FROM nutri_bot.off_product""", String.class);
        };
        return "v" + BUILD_FORMAT + ":" + PackSchema.digest() + ":" + data;
    }
}
