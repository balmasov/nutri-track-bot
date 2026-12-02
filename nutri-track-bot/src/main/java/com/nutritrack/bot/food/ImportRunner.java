package com.nutritrack.bot.food;

import com.nutritrack.bot.food.fdc.FdcImportProperties;
import com.nutritrack.bot.food.fdc.FdcImportReport;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.fdc.FdcSourceResolver;
import com.nutritrack.bot.food.off.OffDumpImporter;
import com.nutritrack.bot.food.off.OffProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One-off import mode (see {@link ImportCommand}):
 * <ul>
 *     <li>{@code --import-fdc[=<zip-or-dir-or-url>,...]} — FDC CSV releases; without a value the
 *         {@code fdc.import.sources} (FDC_IMPORT_SOURCES) are used;</li>
 *     <li>{@code --import-off[=<jsonl(.gz)-path-or-url>]} — Open Food Facts dump; default {@code off.dump-url}.</li>
 * </ul>
 * Does nothing in normal bot runs.
 */
@Component
public class ImportRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(ImportRunner.class);

    private final FdcImporter fdcImporter;
    private final FdcImportProperties fdcProperties;
    private final OffDumpImporter offImporter;
    private final OffProperties offProperties;

    public ImportRunner(FdcImporter fdcImporter, FdcImportProperties fdcProperties, OffDumpImporter offImporter,
                        OffProperties offProperties) {
        this.fdcImporter = fdcImporter;
        this.fdcProperties = fdcProperties;
        this.offImporter = offImporter;
        this.offProperties = offProperties;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (args.containsOption(ImportCommand.IMPORT_FDC)) {
            List<String> sources = values(args, ImportCommand.IMPORT_FDC);
            if (sources.isEmpty()) {
                sources = fdcProperties.sources();
            }
            if (sources.isEmpty()) {
                throw new IllegalArgumentException("--import-fdc needs sources: --import-fdc=<zip,...> or FDC_IMPORT_SOURCES");
            }
            FdcSourceResolver resolver = new FdcSourceResolver(Path.of(fdcProperties.cacheDir()));
            List<Path> archives = new ArrayList<>();
            for (String source : sources) {
                try {
                    archives.add(resolver.resolve(source));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            List<FdcImportReport> reports = fdcImporter.importAll(archives);
            reports.forEach(report -> logger.info("FDC import result: {}", report));
        }
        if (args.containsOption(ImportCommand.IMPORT_OFF)) {
            List<String> locations = values(args, ImportCommand.IMPORT_OFF);
            offImporter.importFrom(locations.isEmpty() ? offProperties.dumpUrl() : locations.get(0));
        }
    }

    private static List<String> values(ApplicationArguments args, String option) {
        List<String> values = args.getOptionValues(option);
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .flatMap(v -> Arrays.stream(v.split(",")))
                .map(String::strip)
                .filter(v -> !v.isEmpty())
                .toList();
    }
}
