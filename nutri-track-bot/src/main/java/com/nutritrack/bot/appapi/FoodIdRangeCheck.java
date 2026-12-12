package com.nutritrack.bot.appapi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Startup check of {@link FoodIdRange}: stops the application (bot and importer alike, before any import
 * runs) when a food id, or the id sequence, has reached the app's range for user products. The sequence
 * runs ahead of the ids: an upsert takes a value from it even for a row it only updates.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FoodIdRangeCheck implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(FoodIdRangeCheck.class);

    private final JdbcTemplate jdbc;

    public FoodIdRangeCheck(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        check();
    }

    /** @throws IllegalStateException see {@link FoodIdRange#requireBelowUserIds} */
    public void check() {
        long highest = highestId();
        FoodIdRange.requireBelowUserIds(highest);
        if (FoodIdRange.pastHalf(highest)) {
            logger.warn("Food ids have reached {}: more than half of the range below {} is used", highest,
                    FoodIdRange.APP_USER_ID_BASE);
        }
    }

    /** The highest food id in use or already taken from the id sequence. */
    public long highestId() {
        Long highest = jdbc.queryForObject("""
                SELECT GREATEST(
                    coalesce((SELECT max(id) FROM nutri_bot.food), 0),
                    coalesce(pg_sequence_last_value(pg_get_serial_sequence('nutri_bot.food', 'id')::regclass), 0))""",
                Long.class);
        return highest == null ? 0 : highest;
    }
}
