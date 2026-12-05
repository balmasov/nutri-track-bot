package com.nutritrack.bot.food.fdc;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * {@code fdc.import.*}: what {@code --import-fdc} without a value imports, and where downloads are cached.
 *
 * @param sources  FDC CSV zips (URLs or paths), e.g. from FDC_IMPORT_SOURCES
 * @param cacheDir download directory (FDC_IMPORT_CACHE_DIR)
 */
@ConfigurationProperties("fdc.import")
public record FdcImportProperties(List<String> sources, String cacheDir) {

    public FdcImportProperties {
        sources = sources == null ? List.of() : sources.stream().map(String::strip).filter(s -> !s.isEmpty()).toList();
        cacheDir = cacheDir == null || cacheDir.isBlank() ? System.getProperty("java.io.tmpdir") + "/fdc-import" : cacheDir;
    }
}
