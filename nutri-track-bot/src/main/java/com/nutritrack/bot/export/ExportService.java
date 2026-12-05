package com.nutritrack.bot.export;

import com.nutritrack.bot.config.MessageKey;
import com.nutritrack.bot.diary.bot.DiaryTexts;
import com.nutritrack.bot.diary.model.DisplayUnit;
import com.nutritrack.bot.diary.model.Units;
import com.nutritrack.bot.diary.model.UserProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.nutritrack.bot.export.ExportTable.col;

/**
 * Builds a user's data export (free forever): diary entries of the chosen period with their snapshot values and
 * source, every recipe version with its ingredients, and the products the user added from a label. Rows are
 * streamed from one read-only, repeatable-read transaction (a consistent snapshot) into CSV/XLSX parts of at most
 * {@code export.max-file-size}. Grams are canonical (an {@code ounces} column is added for users who display
 * ounces); dates are the user's local dates.
 */
@Service
public class ExportService {

    private static final Logger logger = LoggerFactory.getLogger(ExportService.class);

    static final String YES = "yes";
    static final String NO = "no";

    /** The result: files in order (temporary; the caller deletes them with {@link #delete}) and what is in them. */
    public record Export(List<Path> files, LocalDate from, LocalDate to, long diaryEntries, long recipes,
                         long recipeVersions, long products, boolean containsOff) {

        public boolean empty() {
            return diaryEntries == 0 && recipes == 0 && products == 0;
        }
    }

    private final ExportRepository repository;
    private final ExportProperties properties;
    private final TransactionTemplate snapshot;
    private final DiaryTexts t;
    private final Clock clock;

    public ExportService(ExportRepository repository, ExportProperties properties, TransactionTemplate transactions,
                         DiaryTexts t, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        // A copy of the shared template: one read-only snapshot for all tables.
        this.snapshot = new TransactionTemplate(transactions.getTransactionManager());
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.t = t;
        this.clock = clock;
    }

    public static ExportTable diaryTable(boolean ounces) {
        List<ExportTable.Column> columns = new ArrayList<>(List.of(col("date", 12), col("time", 8), col("meal"),
                col("item", 48), col("type", 13), col("grams")));
        if (ounces) {
            columns.add(col("ounces"));
        }
        columns.addAll(List.of(col("servings"), col("kcal"), col("protein_g"), col("fat_g"), col("carbs_g"),
                col("source", 15), col("fdc_id"), col("off_code", 15), col("recipe_id"), col("recipe_version", 16),
                col("entry_id")));
        return new ExportTable("diary", List.copyOf(columns));
    }

    public static final ExportTable RECIPES = new ExportTable("recipes", List.of(col("recipe_id"), col("recipe", 32),
            col("version"), col("status"), col("created", 12), col("cooked", 12), col("archived", 12),
            col("weight_only", 12), col("raw_weight_g", 14), col("cooked_weight_g", 16), col("cookware", 16),
            col("gross_weight_g", 15), col("tare_g"), col("kcal_total", 12), col("protein_total_g", 16),
            col("fat_total_g", 13), col("carbs_total_g", 15), col("kcal_100g_cooked", 18),
            col("protein_100g_cooked", 21), col("fat_100g_cooked", 17), col("carbs_100g_cooked", 19)));

    public static final ExportTable INGREDIENTS = new ExportTable("recipe_ingredients", List.of(col("recipe_id"),
            col("recipe", 32), col("version"), col("ingredient", 48), col("state"), col("raw_grams", 12),
            col("source", 15), col("fdc_id"), col("note", 20)));

    public static final ExportTable PRODUCTS = new ExportTable("products", List.of(col("product_id", 12),
            col("barcode", 15), col("name", 32), col("serving", 20), col("serving_size", 14), col("serving_unit", 14),
            col("kcal_serving", 14), col("protein_serving_g", 19), col("fat_serving_g", 15),
            col("carbs_serving_g", 17), col("per_100_unit", 14), col("kcal_100", 10), col("protein_100_g", 15),
            col("fat_100_g", 11), col("carbs_100_g", 13), col("saved_as_typed", 16), col("added", 12),
            col("source")));

    /** Writes the export; an export without any entry, recipe or product has no files. */
    public Export export(UserProfile profile, ExportPeriod period, ExportFormat format, Locale locale) {
        LocalDate today = profile.today(clock);
        LocalDate from = period.from(today);
        boolean ounces = profile.displayUnit() == DisplayUnit.OZ;
        long[] counts = new long[4];
        boolean[] off = new boolean[1];
        ExportFileWriter writer = ExportFileWriter.of(format, properties.maxFileSize().toBytes(),
                part -> about(part, profile, period, from, today, format, locale));
        try {
            snapshot.executeWithoutResult(status -> {
                try {
                    writeTables(writer, profile, from, ounces, counts, off);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            Export export = new Export(List.of(), from, today, counts[0], counts[1], counts[2], counts[3], off[0]);
            if (export.empty()) {
                writer.abort();
                return export;
            }
            List<Path> files = writer.finish();
            for (Path file : files) {
                long size = Files.size(file);
                if (size > properties.maxFileSize().toBytes()) {
                    logger.warn("Export part {} is {} bytes, more than export.max-file-size", file, size);
                }
            }
            return new Export(files, from, today, counts[0], counts[1], counts[2], counts[3], off[0]);
        } catch (IOException e) {
            writer.abort();
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            writer.abort();
            throw e;
        }
    }

    public static void delete(Export export) {
        for (Path file : export.files()) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                logger.warn("Could not delete export file {}: {}", file, e.getMessage());
            }
        }
    }

    private void writeTables(ExportFileWriter writer, UserProfile profile, LocalDate from, boolean ounces,
                             long[] counts, boolean[] off) throws IOException {
        long userId = profile.userId();
        ZoneId zone = profile.zone();
        DateTimeFormatter time = DateTimeFormatter.ofPattern("HH:mm");

        writer.start(diaryTable(ounces));
        repository.diary(userId, from, row -> {
            List<Object> cells = new ArrayList<>(List.of(row.date(),
                    row.createdAt() == null ? "" : time.format(row.createdAt().atZone(zone)), row.meal(),
                    row.description(), type(row)));
            cells.add(round(row.grams()));
            if (ounces) {
                cells.add(row.grams() == null ? null : round(BigDecimal.valueOf(Units.gramsToOunces(row.grams().doubleValue()))));
            }
            cells.addAll(Arrays.asList(round(row.servings()), round(row.kcal()), round(row.protein()),
                    round(row.fat()), round(row.carbs()), row.source(), fdcId(row.foodSource(), row.foodSourceRef()),
                    row.offCode(), row.recipeId(), row.recipeVersion(), row.id()));
            boolean fromOff = "off".equals(row.source()) || row.offCode() != null;
            off[0] |= fromOff;
            counts[0]++;
            write(writer, cells, fromOff);
        });

        writer.start(RECIPES);
        long[] lastRecipe = {-1};
        repository.recipeVersions(userId, row -> {
            if (row.recipeId() != lastRecipe[0]) {
                lastRecipe[0] = row.recipeId();
                counts[1]++;
            }
            if (row.versionNo() != null) {
                counts[2]++;
            }
            write(writer, Arrays.asList(row.recipeId(), row.name(), row.versionNo(), row.status(),
                    date(row.versionCreatedAt() != null ? row.versionCreatedAt() : row.createdAt(), zone),
                    date(row.readyAt(), zone), date(row.archivedAt(), zone),
                    row.versionNo() == null ? null : yesNo(row.weightOnly()), round(row.rawTotal()),
                    round(row.cookedWeight()), row.cookware(), round(row.grossWeight()), round(row.tare()),
                    round(row.kcalTotal()), round(row.proteinTotal()), round(row.fatTotal()), round(row.carbsTotal()),
                    round(row.kcal100()), round(row.protein100()), round(row.fat100()), round(row.carbs100())), false);
        });

        writer.start(INGREDIENTS);
        repository.ingredients(userId, row -> write(writer, Arrays.asList(row.recipeId(), row.recipe(),
                row.versionNo(), row.food(), row.state(), round(row.rawGrams()), row.source(),
                fdcId(row.source(), row.sourceRef()), row.note()), false));

        writer.start(PRODUCTS);
        repository.userProducts(userId, row -> {
            counts[3]++;
            write(writer, Arrays.asList(row.foodId(), row.gtin(), row.name(), row.servingText(),
                    round(row.servingSize()), row.servingUnit(), round(row.kcalServing()), round(row.proteinServing()),
                    round(row.fatServing()), round(row.carbsServing()), row.basisUnit(), round(row.kcal100()),
                    round(row.protein100()), round(row.fat100()), round(row.carbs100()),
                    row.userConfirmed() == null ? null : yesNo(row.userConfirmed()), date(row.addedAt(), zone),
                    "user"), false);
        });
    }

    private static void write(ExportFileWriter writer, List<?> cells, boolean off) {
        try {
            writer.row(cells, off);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What an entry was logged from. */
    static String type(ExportRepository.DiaryRow row) {
        if (row.offCode() != null) {
            return "off_product";
        }
        if (row.recipeId() != null) {
            return "recipe";
        }
        if (row.foodId() != null) {
            return "user".equals(row.foodSource()) ? "user_product" : "food";
        }
        return row.grams() == null ? "quick_add" : "food";
    }

    static String fdcId(String source, String sourceRef) {
        return source != null && source.startsWith("fdc_") ? sourceRef : null;
    }

    /** Two decimals, no trailing zeros. */
    static BigDecimal round(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal rounded = value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros();
        return rounded.scale() < 0 ? rounded.setScale(0) : rounded;
    }

    private static LocalDate date(Instant instant, ZoneId zone) {
        return instant == null ? null : instant.atZone(zone).toLocalDate();
    }

    private static String yesNo(boolean value) {
        return value ? YES : NO;
    }

    // --- about lines (README.txt / about sheet) -------------------------------------------------------------

    List<String> about(ExportFileWriter.PartInfo part, UserProfile profile, ExportPeriod period, LocalDate from,
                       LocalDate today, ExportFormat format, Locale locale) {
        List<String> lines = new ArrayList<>();
        lines.add(t.msg(MessageKey.EXPORT_ABOUT_TITLE, locale));
        lines.add(t.msg(MessageKey.EXPORT_ABOUT_CREATED, locale,
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(profile.now(clock)), profile.zone().getId()));
        lines.add(t.msg(MessageKey.EXPORT_ABOUT_PERIOD, locale, periodText(period, from, today, locale)));
        if (part.split()) {
            lines.add(t.msg(MessageKey.EXPORT_ABOUT_PART, locale, part.number()));
        }
        lines.add(t.msg(MessageKey.EXPORT_ABOUT_UNITS, locale, profile.zone().getId()));
        lines.add(t.msg(MessageKey.EXPORT_ABOUT_TABLES, locale));
        if (format == ExportFormat.CSV) {
            lines.add(t.msg(MessageKey.EXPORT_ABOUT_CSV, locale));
        }
        lines.add("");
        lines.add(t.msg(MessageKey.EXPORT_ATTRIBUTION_FDC, locale));
        if (part.containsOff()) {
            lines.add(t.msg(MessageKey.EXPORT_ATTRIBUTION_OFF, locale));
        }
        return lines;
    }

    /** "Last 30 days (2026-11-03 – 2026-12-02)", "All time". */
    public String periodText(ExportPeriod period, LocalDate from, LocalDate today, Locale locale) {
        String name = periodName(period, locale);
        return from == null ? name : t.msg(MessageKey.EXPORT_PERIOD_RANGE, locale, name, from, today);
    }

    public String periodName(ExportPeriod period, Locale locale) {
        return t.msg(switch (period) {
            case LAST_30_DAYS -> MessageKey.EXPORT_PERIOD_30D;
            case THIS_YEAR -> MessageKey.EXPORT_PERIOD_YEAR;
            case ALL -> MessageKey.EXPORT_PERIOD_ALL;
        }, locale);
    }
}
