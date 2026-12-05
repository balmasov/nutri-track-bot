package com.nutritrack.bot.food.fdc;

import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads the reviewed Russian synonyms ({@code db/seed/food_alias_ru.csv}: source, fdc_id, alias_ru,
 * name_en) into {@code food_alias}. Rows are matched by FDC id; if a newer FDC release changed the id,
 * by the exact English name within the same source. Foods that are not imported are skipped.
 * Seed aliases are replaced on every run.
 */
@Component
public class AliasSeedLoader {

    private static final Logger logger = LoggerFactory.getLogger(AliasSeedLoader.class);

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Resource seed;

    public AliasSeedLoader(JdbcTemplate jdbc,
                           TransactionTemplate transactions,
                           @Value("${food.alias-seed:classpath:db/seed/food_alias_ru.csv}") Resource seed) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.seed = seed;
    }

    record SeedRow(String source, String fdcId, String alias, String nameEn) {
    }

    /** @return number of aliases stored */
    public int load() {
        List<SeedRow> rows = read();
        // Seeds reference generic foods only; resolve ids in memory (a few thousand rows).
        Map<String, Long> byRef = new HashMap<>();
        Map<String, Long> byName = new HashMap<>();
        jdbc.query("SELECT id, source, source_ref, name_en, active FROM nutri_bot.food WHERE is_generic ORDER BY active, id",
                rs -> {
                    long id = rs.getLong("id");
                    String source = rs.getString("source");
                    byRef.put(source + "#" + rs.getString("source_ref"), id);
                    if (rs.getBoolean("active")) {
                        byName.put(source + "#" + rs.getString("name_en").toLowerCase(Locale.ROOT), id);
                    }
                });
        Set<String> seen = new HashSet<>();
        List<Object[]> inserts = new ArrayList<>();
        for (SeedRow row : rows) {
            Long foodId = byRef.get(row.source() + "#" + row.fdcId());
            if (foodId == null && row.nameEn() != null) {
                foodId = byName.get(row.source() + "#" + row.nameEn().toLowerCase(Locale.ROOT));
            }
            if (foodId != null && seen.add(foodId + "#" + row.alias())) {
                inserts.add(new Object[]{foodId, row.alias()});
            }
        }
        transactions.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM nutri_bot.food_alias WHERE source = 'seed'");
            jdbc.batchUpdate("""
                    INSERT INTO nutri_bot.food_alias (food_id, lang, alias, source) VALUES (?, 'ru', ?, 'seed')
                    ON CONFLICT (food_id, lang, alias) DO NOTHING""", inserts);
        });
        logger.info("Seed aliases: {} of {} rows matched an imported food", inserts.size(), rows.size());
        return inserts.size();
    }

    private List<SeedRow> read() {
        if (!seed.exists()) {
            logger.warn("Alias seed {} not found", seed);
            return List.of();
        }
        List<SeedRow> rows = new ArrayList<>();
        try (CSVParser parser = Csv.parse(new InputStreamReader(seed.getInputStream(), StandardCharsets.UTF_8))) {
            for (CSVRecord record : parser) {
                String source = Csv.text(record, "source");
                String fdcId = Csv.text(record, "fdc_id");
                String alias = Csv.text(record, "alias_ru");
                if (source != null && fdcId != null && alias != null) {
                    rows.add(new SeedRow(source, fdcId, com.nutritrack.bot.food.search.SearchQuery.normalize(alias), Csv.text(record, "name_en")));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read alias seed " + seed, e);
        }
        return rows;
    }
}
