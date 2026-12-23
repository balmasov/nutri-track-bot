// The payloads of the app food API (docs/api/app-food-api.yaml). Objects named after a table are rows of the local
// tables: one field per column, named like the column, so they are stored without translation.
@file:Suppress("PropertyName")

package com.nutritrack.shared.net

import kotlinx.serialization.Serializable

/** A row of `food`. Values per 100 g (per 100 ml when `basis_unit` is `ml`); null = unknown. */
@Serializable
data class ApiFood(
    val id: Long,
    val source: String,
    val source_ref: String,
    val name_en: String,
    val brand: String? = null,
    val search_name: String,
    val state: String = "unknown",
    val cooking_method: String? = null,
    val basis_unit: String = "g",
    val kcal_100g: Double? = null,
    val protein_100g: Double? = null,
    val fat_100g: Double? = null,
    val carbs_100g: Double? = null,
    val fiber_100g: Double? = null,
    val sugars_100g: Double? = null,
    val sodium_mg_100g: Double? = null,
    val water_100g: Double? = null,
    val energy_nutrient_id: Long? = null,
    val confidence: Long,
    val is_generic: Long,
    /** By the server's threshold; the app recomputes it with its own when it stores the row. */
    val energy_dense: Long = 0,
    val superseded_by: Long? = null,
    val active: Long = 1,
)

/** A row of `food_portion` without `id` (child rows have no stable ids). */
@Serializable
data class ApiFoodPortion(
    val food_id: Long,
    val description: String,
    val gram_weight: Double,
    val is_default: Long = 0,
    val seq: Long? = null,
)

/** A row of `branded_serving`; values per label serving. */
@Serializable
data class ApiBrandedServing(
    val food_id: Long,
    val serving_size: Double? = null,
    val serving_unit: String? = null,
    val household_text: String? = null,
    val kcal: Double? = null,
    val protein: Double? = null,
    val fat: Double? = null,
    val carbs: Double? = null,
    val package_size: Double? = null,
)

@Serializable
data class ApiFoodAlias(val food_id: Long, val lang: String, val alias: String)

@Serializable
data class ApiFoodBarcode(val gtin: String, val food_id: Long)

@Serializable
data class ApiRawCookedPair(
    val raw_food_id: Long,
    val cooked_food_id: Long,
    val method: String? = null,
    val yield_factor: Double? = null,
    val source: String,
)

/** A row of `off_product` (Open Food Facts, ODbL). */
@Serializable
data class ApiOffProduct(
    val code: String,
    val product_name: String? = null,
    val brands: String? = null,
    val kcal_100g: Double,
    val protein_100g: Double? = null,
    val fat_100g: Double? = null,
    val carbs_100g: Double? = null,
    val fiber_100g: Double? = null,
    val sugars_100g: Double? = null,
    val sodium_mg_100g: Double? = null,
    val serving_size: String? = null,
    val serving_quantity: Double? = null,
    val countries_tags: String? = null,
    val last_modified_t: Long? = null,
    val origin: String,
    val package_quantity: Double? = null,
    val fetched_at: Long,
)

/** `GET /foods/{id}`: a food with its child rows; [pair_foods] are the other foods of [raw_cooked_pair]. */
@Serializable
data class ApiFoodDetail(
    val food: ApiFood,
    val food_portion: List<ApiFoodPortion> = emptyList(),
    val branded_serving: ApiBrandedServing? = null,
    val food_alias: List<ApiFoodAlias> = emptyList(),
    val food_barcode: List<ApiFoodBarcode> = emptyList(),
    val raw_cooked_pair: List<ApiRawCookedPair> = emptyList(),
    val pair_foods: List<ApiFood> = emptyList(),
)

@Serializable
internal data class ApiSearchResponse(val foods: List<ApiFood> = emptyList())

/** `GET /barcodes/{gtin}`: [food] when FDC Branded answered, [off_product] when Open Food Facts did. */
@Serializable
data class ApiBarcodeResponse(
    val gtin: String,
    val source: String,
    val food: ApiFoodDetail? = null,
    val off_product: ApiOffProduct? = null,
    val licence: String = "",
    val licenceUrl: String = "",
    val attribution: String = "",
)

/** An error body: `{ "error": "<code>" }`, plus `reason` and `gtin` for a barcode that was not found. */
@Serializable
internal data class ApiError(val error: String = "", val reason: String? = null, val gtin: String? = null)

/** `GET /status`: which app versions the server supports ([AppStatusCheck]). */
@Serializable
internal data class ApiStatus(val minSupportedVersionCode: Int, val latestVersionCode: Int, val noticeKey: String? = null) {
    val valid: Boolean get() = minSupportedVersionCode >= 1 && latestVersionCode >= minSupportedVersionCode
}

/**
 * `GET /packs/manifest`.
 *
 * @param signed the same list with a signature. The app installs only what is in there ([com.nutritrack.shared.packs.PackSignature]);
 *               [packs] beside it is what apps from before the signature read, and is not trusted. Null: a server
 *               without a signing key.
 */
@Serializable
data class PackManifest(
    val generatedAt: String? = null,
    val packs: List<PackEntry> = emptyList(),
    val signed: SignedPackManifest? = null,
) {
    fun find(name: String): PackEntry? = packs.firstOrNull { it.name == name }
}

/**
 * The pack list with its signature: [PackManifest.signed] of our server, and the file `manifest.signed.json` beside
 * the copies of the packs in the GitHub release.
 *
 * @param manifest  base64url without padding of a JSON document ([SignedPackList]); the signature covers these bytes
 * @param signature base64url without padding of the Ed25519 signature
 */
@Serializable
data class SignedPackManifest(val manifest: String, val signature: String)

/**
 * What is inside [SignedPackManifest.manifest]. Its packs have no [PackEntry.path]: where a file is fetched from
 * follows from the host that is asked.
 *
 * @param format 1; a document this app cannot read has another number
 */
@Serializable
data class SignedPackList(val format: Int, val generatedAt: String? = null, val packs: List<PackEntry> = emptyList())

/**
 * One published pack.
 *
 * @param path                download path on our server; empty in a signed list ([SignedPackList])
 * @param size                bytes of the `.sqlite.gz` file; [sha256] is of that file, lower-case hex
 * @param rowCounts           rows per table the pack fills
 * @param minAppSchemaVersion lowest version of the app's database schema that can read the pack
 */
@Serializable
data class PackEntry(
    val name: String,
    val version: String,
    val path: String = "",
    val builtAt: String = "",
    val size: Long,
    val uncompressedSize: Long = 0,
    val sha256: String,
    val rowCounts: Map<String, Long> = emptyMap(),
    val sourceReleases: Map<String, String> = emptyMap(),
    val licence: String = "",
    val licenceUrl: String = "",
    val licenceNotice: String = "",
    val attribution: String = "",
    val minAppSchemaVersion: Int = 1,
)
