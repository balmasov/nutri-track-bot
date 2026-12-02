package com.nutritrack.bot.food.fdc;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * Keeps one branded record per normalized GTIN. FDC publishes a new record for every update of a
 * product, so one GTIN can have many. The winner is: not discontinued over discontinued, then the
 * latest {@code modified_date}, then the latest {@code available_date}, then the highest fdc_id.
 */
public final class BrandedDeduplicator {

    static final Comparator<BrandedRecord> PREFERENCE = Comparator
            .comparing((BrandedRecord r) -> !r.discontinued())
            .thenComparing(BrandedRecord::modifiedDate, Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()))
            .thenComparing(BrandedRecord::availableDate, Comparator.nullsFirst(Comparator.<LocalDate>naturalOrder()))
            .thenComparingLong(BrandedRecord::fdcId);

    private final Map<String, BrandedRecord> best = new HashMap<>();
    private long offered;

    public void offer(BrandedRecord record) {
        offered++;
        best.merge(record.gtin(), record, (a, b) -> PREFERENCE.compare(a, b) >= 0 ? a : b);
    }

    public Collection<BrandedRecord> winners() {
        return best.values();
    }

    public long offered() {
        return offered;
    }

    public long duplicatesDropped() {
        return offered - best.size();
    }
}
