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
 * Barcode lookup: {@code food_barcode} (FDC Branded) → the user's own products added from the label
 * ({@code food_barcode_user}) → {@code off_product} (OFF dump/cache) → live OFF API call (last resort,
 * rate limited, answer cached) → not found. A typed 8-digit code is tried as EAN-8 and then as UPC-E
 * expanded to UPC-A.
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

    /** A product the user added from its label (food.source = user). */
    public record FoundUserProduct(String gtin, FoodItem food) implements Result {
    }

    /**
     * @param reason whether Open Food Facts was asked: {@link Reason#NOT_KNOWN} (asked now or recently, it does
     *               not know the barcode) or {@link Reason#LIVE_UNAVAILABLE} (the live lookup is switched off,
     *               out of budget or failed, so the product may still exist)
     */
    public record NotFound(String gtin, Reason reason) implements Result {

        public enum Reason { NOT_KNOWN, LIVE_UNAVAILABLE }

        public NotFound(String gtin) {
            this(gtin, Reason.NOT_KNOWN);
        }
    }

    /** Outcome of the last-resort live lookup. */
    private record LiveAnswer(Optional<OffProduct> product, NotFound.Reason reason) {

        static LiveAnswer none(NotFound.Reason reason) {
            return new LiveAnswer(Optional.empty(), reason);
        }
    }

    /** @param barcode digits as typed; leading zeros do not matter (no user products) */
    public Result lookup(String barcode) {
        return lookup(null, barcode);
    }

    /**
     * @param userId  whose own products are included (null: none)
     * @param barcode digits as typed; leading zeros do not matter
     */
    public Result lookup(Long userId, String barcode) {
        List<String> candidates = Gtin.candidates(barcode);
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("Not a barcode: " + barcode);
        }
        return lookupCandidates(userId, candidates);
    }

    /** A decoded symbol, already normalized (UPC-E expanded): exactly this GTIN. */
    public Result lookupGtin(Long userId, String normalizedGtin) {
        return lookupCandidates(userId, List.of(normalizedGtin));
    }

    private Result lookupCandidates(Long userId, List<String> candidates) {
        for (String gtin : candidates) {
            Optional<Result> local = local(userId, gtin);
            if (local.isPresent()) {
                recordRequest(gtin);
                return local.get();
            }
        }
        String gtin = candidates.get(0);
        OffsetDateTime lastLiveCheck = recordRequest(gtin);
        LiveAnswer live = liveLookup(gtin, lastLiveCheck);
        return live.product().<Result>map(p -> new FoundOff(gtin, p)).orElse(new NotFound(gtin, live.reason()));
    }

    private Optional<Result> local(Long userId, String gtin) {
        Optional<FoodItem> food = foods.findByBarcode(gtin);
        if (food.isPresent()) {
            return Optional.of(new FoundFood(gtin, food.get()));
        }
        if (userId != null) {
            Optional<FoodItem> own = foods.findUserProduct(userId, gtin);
            if (own.isPresent()) {
                return Optional.of(new FoundUserProduct(gtin, own.get()));
            }
        }
        return offProducts.find(gtin).map(off -> new FoundOff(gtin, off));
    }

    private LiveAnswer liveLookup(String gtin, OffsetDateTime lastCheck) {
        if (!offLive.enabled()) {
            return LiveAnswer.none(NotFound.Reason.LIVE_UNAVAILABLE);
        }
        if (lastCheck != null && lastCheck.plus(offProperties.live().recheckAfter()).isAfter(OffsetDateTime.now())) {
            return LiveAnswer.none(NotFound.Reason.NOT_KNOWN); // asked recently and OFF did not know it
        }
        if (!offLive.tryAcquire()) {
            logger.info("Open Food Facts live lookup budget used up; a barcode was not looked up");
            return LiveAnswer.none(NotFound.Reason.LIVE_UNAVAILABLE);
        }
        jdbc.update("UPDATE nutri_bot.barcode_request SET off_live_checked_at = now() WHERE gtin = ?", gtin);
        try {
            Optional<OffProduct> product = offLive.fetch(Gtin.toEan13(gtin));
            product.ifPresent(p -> offProducts.upsert(List.of(p)));
            return new LiveAnswer(product.flatMap(p -> offProducts.find(p.code())), NotFound.Reason.NOT_KNOWN);
        } catch (IOException e) {
            // Never the barcode. Only our own messages ("returned HTTP 503"): others can quote the address or the answer.
            logger.warn("Open Food Facts live lookup failed: {}",
                    e.getClass() == IOException.class ? e.getMessage() : e.getClass().getSimpleName());
            return LiveAnswer.none(NotFound.Reason.LIVE_UNAVAILABLE);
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
