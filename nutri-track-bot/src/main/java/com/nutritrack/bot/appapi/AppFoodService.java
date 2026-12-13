package com.nutritrack.bot.appapi;

import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.Gtin;
import com.nutritrack.bot.food.search.BarcodeLookupService;
import com.nutritrack.bot.food.search.FoodSearchService;
import com.nutritrack.bot.food.search.SearchQuery;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the app API answers: the bot's own search ranking and barcode lookup order, without a user (no
 * recipes, no label products of bot users), as rows of the app's local tables.
 */
@Service
public class AppFoodService {

    public static final int MIN_QUERY_LENGTH = 2;
    public static final int MAX_QUERY_LENGTH = 100;
    public static final int MAX_LIMIT = 50;
    public static final int DEFAULT_LIMIT = 20;

    /** A scanned or typed code: EAN-8 / UPC-E (8), UPC-A (12), EAN-13 (13) or GTIN-14 digits. */
    private static final Pattern BARCODE = Pattern.compile("\\d{8}|\\d{12,14}");

    private final FoodSearchService search;
    private final BarcodeLookupService barcodes;
    private final AppFoodRepository repository;

    public AppFoodService(FoodSearchService search, BarcodeLookupService barcodes, AppFoodRepository repository) {
        this.search = search;
        this.barcodes = barcodes;
        this.repository = repository;
    }

    /** Ranked reference foods for a text in English or Russian. */
    public AppDto.SearchResponse search(String text, int limit) {
        List<Long> ids = search.searchReference(SearchQuery.parse(text), limit).stream().map(FoodItem::id).toList();
        return new AppDto.SearchResponse(repository.foods(ids));
    }

    public Optional<AppDto.FoodDetail> food(long id) {
        return repository.food(id).map(this::detail);
    }

    /**
     * FDC Branded → Open Food Facts table → live Open Food Facts lookup (rate limited, cached).
     *
     * @throws AppApiException 400 for something that is not a barcode, 404 with a reason when no source has it
     */
    public AppDto.BarcodeResponse barcode(String digits) {
        if (digits == null || !BARCODE.matcher(digits).matches() || Gtin.candidates(digits).isEmpty()) {
            throw AppApiException.badRequest("bad_barcode");
        }
        return switch (barcodes.lookup(digits)) {
            case BarcodeLookupService.FoundFood found -> fdc(found.gtin(), found.food().id());
            // Not reachable without a user id; answered like an FDC product if it ever is a reference food.
            case BarcodeLookupService.FoundUserProduct found -> fdc(found.gtin(), found.food().id());
            case BarcodeLookupService.FoundOff found -> off(found.gtin(), found.product().code());
            case BarcodeLookupService.NotFound notFound -> throw notFound(notFound);
        };
    }

    private AppDto.BarcodeResponse fdc(String gtin, long foodId) {
        AppDto.FoodDetail detail = food(foodId)
                .orElseThrow(() -> new AppApiException(HttpStatus.NOT_FOUND, new AppDto.Error("not_found", "not_in_any_source", gtin)));
        return new AppDto.BarcodeResponse(gtin, AppFoodRepository.BRANDED_SOURCE, detail, null,
                DataLicences.FDC.id(), DataLicences.FDC.url(), DataLicences.FDC.attribution());
    }

    private AppDto.BarcodeResponse off(String gtin, String code) {
        Map<String, Object> product = repository.offProduct(code)
                .orElseThrow(() -> new AppApiException(HttpStatus.NOT_FOUND, new AppDto.Error("not_found", "not_in_any_source", gtin)));
        String source = "api".equals(product.get("origin")) ? "off_live" : "off_dump";
        return new AppDto.BarcodeResponse(gtin, source, null, product,
                DataLicences.OFF.id(), DataLicences.OFF.url(), DataLicences.OFF.attribution());
    }

    private static AppApiException notFound(BarcodeLookupService.NotFound notFound) {
        String reason = notFound.reason() == BarcodeLookupService.NotFound.Reason.LIVE_UNAVAILABLE
                ? "live_lookup_unavailable" : "not_in_any_source";
        return new AppApiException(HttpStatus.NOT_FOUND, new AppDto.Error("not_found", reason, notFound.gtin()));
    }

    private AppDto.FoodDetail detail(Map<String, Object> food) {
        long id = (Long) food.get("id");
        List<Map<String, Object>> pairs = repository.pairs(id);
        Set<Long> others = new LinkedHashSet<>();
        for (Map<String, Object> pair : pairs) {
            others.add((Long) pair.get("raw_food_id"));
            others.add((Long) pair.get("cooked_food_id"));
        }
        others.remove(id);
        return new AppDto.FoodDetail(food,
                withoutIds(repository.portions(id)),
                repository.brandedServing(id).orElse(null),
                withoutIds(repository.aliases(id)),
                repository.barcodes(id),
                withoutIds(pairs),
                repository.foods(new ArrayList<>(others)));
    }

    private static List<Map<String, Object>> withoutIds(List<Map<String, Object>> rows) {
        return rows.stream().map(AppTables::withoutId).toList();
    }
}
