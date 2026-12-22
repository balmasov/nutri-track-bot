package com.nutritrack.bot.appapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/**
 * JSON of the app API (contract: {@code docs/api/app-food-api.yaml}). Rows of the app's local tables are
 * maps built by {@link AppTables}: keys are the app's column names, values can be stored as they are.
 * The keys of {@link FoodDetail} are the app's table names.
 */
public final class AppDto {

    private AppDto() {
    }

    /** Ranked foods: rows of the app's {@code food} table. */
    public record SearchResponse(List<Map<String, Object>> foods) {
    }

    /**
     * One food with everything the app stores for it.
     *
     * @param food           the {@code food} row
     * @param foodPortion    its {@code food_portion} rows (without ids), default first
     * @param brandedServing its {@code branded_serving} row, or null
     * @param foodAlias      its {@code food_alias} rows (without ids)
     * @param foodBarcode    its {@code food_barcode} rows
     * @param rawCookedPair  the {@code raw_cooked_pair} rows it belongs to (without ids)
     * @param pairFoods      the {@code food} rows of the other foods of those pairs
     */
    public record FoodDetail(Map<String, Object> food,
                             @JsonProperty("food_portion") List<Map<String, Object>> foodPortion,
                             @JsonProperty("branded_serving") Map<String, Object> brandedServing,
                             @JsonProperty("food_alias") List<Map<String, Object>> foodAlias,
                             @JsonProperty("food_barcode") List<Map<String, Object>> foodBarcode,
                             @JsonProperty("raw_cooked_pair") List<Map<String, Object>> rawCookedPair,
                             @JsonProperty("pair_foods") List<Map<String, Object>> pairFoods) {
    }

    /**
     * Answer of a barcode lookup.
     *
     * @param gtin        the normalized barcode (digits without leading zeros)
     * @param source      which source answered: {@code fdc_branded}, {@code off_dump} or {@code off_live}
     * @param food        the product when FDC Branded has it, else null
     * @param offProduct  the {@code off_product} row when Open Food Facts answered, else null
     * @param licence     licence id of the data ({@code CC0-1.0} or {@code ODbL-1.0})
     * @param licenceUrl  the licence text
     * @param attribution text to show with the product; always set for Open Food Facts
     */
    public record BarcodeResponse(String gtin,
                                  String source,
                                  FoodDetail food,
                                  @JsonProperty("off_product") Map<String, Object> offProduct,
                                  String licence,
                                  String licenceUrl,
                                  String attribution) {
    }

    /**
     * Which app versions the server supports. {@code noticeKey} is sent as {@code null} when there is no notice.
     *
     * @param minSupportedVersionCode below it the app asks for an update and stops its food and relay calls
     * @param latestVersionCode       the newest version in the store
     * @param noticeKey               key of a text the app knows, or null
     */
    public record Status(int minSupportedVersionCode, int latestVersionCode, String noticeKey) {
    }

    /**
     * @param error  machine-readable code
     * @param reason more detail for {@code not_found} barcodes, see the OpenAPI file
     * @param gtin   the normalized barcode a lookup was about
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Error(String error, String reason, String gtin) {

        public static Error of(String code) {
            return new Error(code, null, null);
        }
    }
}
