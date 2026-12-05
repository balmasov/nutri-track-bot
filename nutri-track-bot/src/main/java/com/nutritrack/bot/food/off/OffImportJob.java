package com.nutritrack.bot.food.off;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Nightly Open Food Facts dump import ({@code OFF_IMPORT_ENABLED=true}, schedule {@code OFF_IMPORT_CRON}).
 * It messages nobody and changes no user state, so it does not go through the chat executor.
 */
@Component
@ConditionalOnProperty(name = "off.import-job.enabled", havingValue = "true")
public class OffImportJob {

    private static final Logger logger = LoggerFactory.getLogger(OffImportJob.class);

    private final OffDumpImporter importer;
    private final OffProperties properties;

    public OffImportJob(OffDumpImporter importer, OffProperties properties) {
        this.importer = importer;
        this.properties = properties;
    }

    @Scheduled(cron = "${off.import-job.cron:0 30 3 * * *}")
    public void run() {
        try {
            importer.importFrom(properties.dumpUrl());
        } catch (RuntimeException e) {
            logger.error("Nightly Open Food Facts import failed", e);
        }
    }
}
