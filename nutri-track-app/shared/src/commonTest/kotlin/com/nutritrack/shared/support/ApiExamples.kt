package com.nutritrack.shared.support

/**
 * The response examples of the server's contract (`docs/api/app-food-api.yaml`), as JSON. `ApiContractTest` checks
 * that they still equal the examples in that file whenever the file is in the checkout.
 */
object ApiExamples {
    const val BUCKWHEAT_DRY = 3L
    const val BUCKWHEAT_COOKED = 4L
    const val RAISINS = 21L
    const val RAISINS_GTIN = "41143051603"
    const val OAT_BITES_GTIN = "70000000031"

    private const val BUCKWHEAT_DRY_ROW = """{"id":3,"source":"fdc_sr_legacy","source_ref":"170685",
        "name_en":"Buckwheat groats, roasted, dry","brand":null,"search_name":"buckwheat groats roasted dry","state":"dry",
        "cooking_method":null,"basis_unit":"g","kcal_100g":346.0,"protein_100g":11.73,"fat_100g":2.71,"carbs_100g":74.95,
        "fiber_100g":10.3,"sugars_100g":null,"sodium_mg_100g":11.0,"water_100g":8.41,"energy_nutrient_id":1008,
        "confidence":4,"is_generic":1,"energy_dense":1,"superseded_by":null,"active":1}"""

    private const val BUCKWHEAT_COOKED_ROW = """{"id":4,"source":"fdc_sr_legacy","source_ref":"170686",
        "name_en":"Buckwheat groats, roasted, cooked","brand":null,"search_name":"buckwheat groats roasted cooked",
        "state":"cooked","cooking_method":null,"basis_unit":"g","kcal_100g":92.0,"protein_100g":3.38,"fat_100g":0.62,
        "carbs_100g":19.94,"fiber_100g":2.7,"sugars_100g":0.9,"sodium_mg_100g":4.0,"water_100g":75.63,
        "energy_nutrient_id":1008,"confidence":4,"is_generic":1,"energy_dense":0,"superseded_by":null,"active":1}"""

    /** `GET /foods/search`. */
    const val SEARCH = """{"foods":[$BUCKWHEAT_DRY_ROW]}"""

    /** `GET /foods/3`. */
    const val FOOD_DETAIL = """{"food":$BUCKWHEAT_DRY_ROW,
        "food_portion":[{"food_id":3,"description":"1 cup","gram_weight":164.0,"is_default":1,"seq":1}],
        "branded_serving":null,
        "food_alias":[{"food_id":3,"lang":"ru","alias":"гречка"}],
        "food_barcode":[],
        "raw_cooked_pair":[{"raw_food_id":3,"cooked_food_id":4,"method":null,"yield_factor":3.76,"source":"water_ratio"}],
        "pair_foods":[$BUCKWHEAT_COOKED_ROW]}"""

    /** `GET /barcodes/{gtin}`, example `fdc_branded`. */
    const val BARCODE_FDC = """{"gtin":"41143051603","source":"fdc_branded",
        "food":{"food":{"id":21,"source":"fdc_branded","source_ref":"2758802",
            "name_en":"Sun-Maid California Golden Raisins 15 oz Bag in a Box","brand":"Sun-Maid",
            "search_name":"sun maid sun maid california golden raisins 15 oz bag in a box","state":"as_sold",
            "cooking_method":null,"basis_unit":"g","kcal_100g":325.0,"protein_100g":2.5,"fat_100g":0.0,"carbs_100g":80.0,
            "fiber_100g":5.0,"sugars_100g":72.5,"sodium_mg_100g":25.0,"water_100g":null,"energy_nutrient_id":1008,
            "confidence":3,"is_generic":0,"energy_dense":1,"superseded_by":null,"active":1},
          "food_portion":[],
          "branded_serving":{"food_id":21,"serving_size":40.0,"serving_unit":"g","household_text":"1/4 cup","kcal":130.0,
            "protein":1.0,"fat":0.0,"carbs":32.0,"package_size":425.0},
          "food_alias":[],
          "food_barcode":[{"gtin":"41143051603","food_id":21}],
          "raw_cooked_pair":[],
          "pair_foods":[]},
        "off_product":null,
        "licence":"CC0-1.0",
        "licenceUrl":"https://creativecommons.org/publicdomain/zero/1.0/",
        "attribution":"U.S. Department of Agriculture, Agricultural Research Service. FoodData Central. https://fdc.nal.usda.gov"}"""

    /** `GET /barcodes/{gtin}`, example `off`. */
    const val BARCODE_OFF = """{"gtin":"70000000031","source":"off_dump","food":null,
        "off_product":{"code":"70000000031","product_name":"Test oat bites","brands":"Acme","kcal_100g":400.0,
          "protein_100g":10.0,"fat_100g":15.0,"carbs_100g":60.0,"fiber_100g":null,"sugars_100g":null,
          "sodium_mg_100g":null,"serving_size":"1 pouch (30 g)","serving_quantity":30.0,
          "countries_tags":"en:united-states","last_modified_t":1733000000,"origin":"dump","package_quantity":null,
          "fetched_at":1765500000000},
        "licence":"ODbL-1.0",
        "licenceUrl":"https://opendatacommons.org/licenses/odbl/1-0/",
        "attribution":"Data: Open Food Facts (https://world.openfoodfacts.org), © Open Food Facts contributors, ODbL 1.0"}"""

    /** `GET /barcodes/{gtin}`, 404. */
    const val BARCODE_NOT_FOUND = """{"error":"not_found","reason":"not_in_any_source","gtin":"12345678905"}"""

    /** `GET /packs/manifest`. */
    const val STATUS = """{"minSupportedVersionCode":1,"latestVersionCode":3,"noticeKey":null}"""

    const val MANIFEST = """{"generatedAt":"2026-12-13T03:11:42Z","packs":[{"name":"generic","version":"2026-12-13.1",
        "path":"/api/app/v1/packs/generic/2026-12-13.1.sqlite.gz","builtAt":"2026-12-13T03:11:40Z","size":1384231,
        "uncompressedSize":5124096,"sha256":"9f2b6c1d0e8a47f35b6c9d2e1f0a8b7c6d5e4f3a2b1c0d9e8f7a6b5c4d3e2f1a",
        "rowCounts":{"food":14312,"food_portion":41877,"food_alias":2210,"raw_cooked_pair":96,"brand_word":5120},
        "sourceReleases":{"fdc_fndds":"FoodData_Central_survey_food_csv_2024-10-31.zip",
          "fdc_foundation":"FoodData_Central_foundation_food_csv_2026-10-29.zip",
          "fdc_sr_legacy":"FoodData_Central_sr_legacy_food_csv_2018-04.zip"},
        "licence":"CC0-1.0","licenceUrl":"https://creativecommons.org/publicdomain/zero/1.0/",
        "licenceNotice":"USDA FoodData Central data are in the public domain and published under CC0 1.0 Universal (https://creativecommons.org/publicdomain/zero/1.0/). No permission is needed to use them.",
        "attribution":"U.S. Department of Agriculture, Agricultural Research Service. FoodData Central. https://fdc.nal.usda.gov",
        "minAppSchemaVersion":1}],
        "signed":{"manifest":"eyJmb3JtYXQiOjEsImdlbmVyYXRlZEF0IjoiMjAyNi0xMi0xM1QwMzoxMTo0MloiLCJwYWNrcyI6W119",
          "signature":"c2lnbmF0dXJlLW9mLTY0LWJ5dGVzLWFzLWJhc2U2NHVybC13aXRob3V0LXBhZGRpbmctZXhhbXBsZS0wMDAwMA"}}"""
}
