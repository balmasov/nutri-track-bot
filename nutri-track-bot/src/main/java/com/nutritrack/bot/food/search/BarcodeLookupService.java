package com.nutritrack.bot.food.search;

import com.nutritrack.bot.food.FoodRepository;
import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.model.OffProduct;
import com.nutritrack.bot.food.off.OffLiveClient;
import com.nutritrack.bot.food.off.OffProductRepository;
import com.nutritrack.bot.food.off.OffProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Barcode lookup: {@code food_barcode} (FDC Branded) → {@code off_product} (OFF dump/cache) → live
 * OFF API call (last resort, rate limited, answer cached) → not found.
 */
@Service
public class BarcodeLookupService {

    private static final Logger logger = LoggerFactory.getLogger(BarcodeLookupService.class);

    private final FoodRepository foods;
    private final OffProductRepository offProducts;
    private final OffLiveClient offLive;
    private final OffProperties offProperties;
    private final JdbcTemplate jdbc;

    public BarcodeLookupService(FoodRepository foods, OffProductRepository offProducts, OffLiveClient offLive,
                                OffProperties offProperties, JdbcTemplate jdbc) {
        this.foods = foods;
        this.offProducts = offProducts;
        this.offLive = offLive;
        this.offProperties = offProperties;
        this.jdbc = jdbc;
    }

    public sealed interface Result {
        String gtin();
    }

    public record FoundFood(String gtin, FoodItem food) implements Result {
    }

    public record FoundOff(String gtin, OffProduct product) implements Result {
    }

    public record NotFound(String gtin) implements Result {
    }

    /** @param barcode digits as scanned/typed; leading zeros do not matter */
    public Result lookup(String barcode) {
        String gtin = Gtin.normalize(barcode)
                .orElseThrow(() -> new IllegalArgumentException("Not a barcode: " + barcode));
        OffsetDateTime lastLiveCheck = recordRequest(gtin);

        Optional<FoodItem> food = foods.findByBarcode(gtin);
        if (food.isPresent()) {
            return new FoundFood(gtin, food.get());
        }
        Optional<OffProduct> off = offProducts.find(gtin);
        if (off.isPresent()) {
            return new FoundOff(gtin, off.get());
        }
        return liveLookup(gtin, lastLiveCheck).<Result>map(p -> new FoundOff(gtin, p)).orElse(new NotFound(gtin));
    }

    private Optional<OffProduct> liveLookup(String gtin, OffsetDateTime lastCheck) {
        if (!offLive.enabled()) {
            return Optional.empty();
        }
        if (lastCheck != null && lastCheck.plus(offProperties.live().recheckAfter()).isAfter(OffsetDateTime.now())) {
            return Optional.empty(); // asked recently and OFF did not know it
        }
        if (!offLive.tryAcquire()) {
            logger.info("Open Food Facts live lookup budget used up; {} not looked up", gtin);
            return Optional.empty();
        }
        jdbc.update("UPDATE nutri_bot.barcode_request SET off_live_checked_at = now() WHERE gtin = ?", gtin);
        try {
            Optional<OffProduct> product = offLive.fetch(Gtin.toEan13(gtin));
            product.ifPresent(p -> offProducts.upsert(List.of(p)));
            return product.flatMap(p -> offProducts.find(p.code()));
        } catch (IOException e) {
            logger.warn("Open Food Facts live lookup of {} failed: {}", gtin, e.getMessage());
            return Optional.empty();
        }
    }

    /** Counts the request; returns when OFF was last asked live for this barcode. */
    private OffsetDateTime recordRequest(String gtin) {
        return jdbc.queryForObject("""
                INSERT INTO nutri_bot.barcode_request (gtin) VALUES (?)
                ON CONFLICT (gtin) DO UPDATE SET request_count = barcode_request.request_count + 1,
                                                 last_requested_at = now()
                RETURNING off_live_checked_at""", OffsetDateTime.class, gtin);
    }
}
