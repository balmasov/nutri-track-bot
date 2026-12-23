package com.nutritrack.shared.contract

import com.nutritrack.shared.net.ApiBarcodeResponse
import com.nutritrack.shared.net.ApiBrandedServing
import com.nutritrack.shared.net.ApiError
import com.nutritrack.shared.net.ApiFood
import com.nutritrack.shared.net.ApiFoodAlias
import com.nutritrack.shared.net.ApiFoodBarcode
import com.nutritrack.shared.net.ApiFoodDetail
import com.nutritrack.shared.net.ApiFoodPortion
import com.nutritrack.shared.net.ApiOffProduct
import com.nutritrack.shared.net.ApiRawCookedPair
import com.nutritrack.shared.net.ApiSearchResponse
import com.nutritrack.shared.net.ApiStatus
import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.FoodApi
import com.nutritrack.shared.net.PackEntry
import com.nutritrack.shared.net.PackManifest
import com.nutritrack.shared.support.ApiExamples
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.Constructor
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver
import java.util.regex.Pattern
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The app against the server's contract, `docs/api/app-food-api.yaml`:
 * - the JSON the app's tests answer with ([ApiExamples]) is exactly the examples of the contract;
 * - the app's models have the fields of the contract's rows, no more and no fewer;
 * - the paths and limits the client uses are the contract's.
 *
 * Skipped when the contract is not in the checkout (see [ServerFiles]).
 */
@OptIn(ExperimentalSerializationApi::class)
class ApiContractTest {
    /**
     * OpenAPI files are YAML 1.2: only `true` and `false` are booleans, and there are no dates. SnakeYAML reads
     * YAML 1.1, where `off`, `no` and `y` are booleans too, and the contract has an example that is named `off`.
     */
    private class Yaml12Resolver : Resolver() {
        override fun addImplicitResolvers() {
            addImplicitResolver(Tag.BOOL, Pattern.compile("^(?:true|True|TRUE|false|False|FALSE)$"), "tTfF")
            addImplicitResolver(Tag.INT, INT, "-+0123456789")
            addImplicitResolver(Tag.FLOAT, FLOAT, "-+0123456789.")
            addImplicitResolver(Tag.NULL, NULL, "~nN\u0000")
            addImplicitResolver(Tag.NULL, EMPTY, null)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private val contract: Map<String, Any?> by lazy {
        val options = LoaderOptions()
        val yaml = Yaml(Constructor(options), Representer(DumperOptions()), DumperOptions(), options, Yaml12Resolver())
        yaml.load<Any?>(ServerFiles.contract().readText()) as Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.at(vararg keys: String): Map<String, Any?> = keys.fold(this) { map, key ->
        map[key] as? Map<String, Any?> ?: fail("The contract has no ${keys.joinToString(" → ")} (missing: $key)")
    }

    private fun get(path: String) = contract.at("paths", FoodApi.BASE + path, "get")

    private fun body(path: String, status: String) = get(path).at("responses", status, "content", "application/json")

    private fun example(path: String, status: String, name: String? = null): Any? =
        if (name == null) body(path, status)["example"] else body(path, status).at("examples", name)["value"]

    /** YAML and JSON as the same plain values: maps, lists, text, booleans, numbers as doubles, null. */
    private fun plain(value: Any?): Any? = when (value) {
        is Map<*, *> -> value.entries.associate { it.key.toString() to plain(it.value) }
        is List<*> -> value.map(::plain)
        is Number -> value.toDouble()
        else -> value
    }

    private fun plain(element: JsonElement): Any? = when (element) {
        JsonNull -> null
        is JsonObject -> element.mapValues { plain(it.value) }
        is JsonArray -> element.map(::plain)
        is JsonPrimitive -> if (element.isString) element.content else element.booleanOrNull ?: element.double
    }

    private fun assertSame(name: String, json: String, example: Any?) {
        assertTrue(example != null, "The contract has no example for $name")
        assertEquals(plain(example), plain(Json.parseToJsonElement(json)), "ApiExamples.$name is not the contract's example")
    }

    @Test
    fun theExamplesTheAppIsTestedWithAreTheContractsExamples() {
        assertSame("SEARCH", ApiExamples.SEARCH, example("/foods/search", "200"))
        assertSame("FOOD_DETAIL", ApiExamples.FOOD_DETAIL, example("/foods/{id}", "200"))
        assertSame("BARCODE_FDC", ApiExamples.BARCODE_FDC, example("/barcodes/{gtin}", "200", "fdc_branded"))
        assertSame("BARCODE_OFF", ApiExamples.BARCODE_OFF, example("/barcodes/{gtin}", "200", "off"))
        assertSame("BARCODE_NOT_FOUND", ApiExamples.BARCODE_NOT_FOUND, example("/barcodes/{gtin}", "404"))
        assertSame("MANIFEST", ApiExamples.MANIFEST, example("/packs/manifest", "200"))
        assertSame("STATUS", ApiExamples.STATUS, example("/status", "200"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun row(example: Any?, vararg keys: String): Map<String, Any?> {
        var value = example
        for (key in keys) {
            value = (value as? Map<String, Any?>)?.get(key) ?: fail("The example has no ${keys.joinToString(" → ")}")
            if (value is List<*>) value = value.firstOrNull() ?: fail("The example's ${keys.joinToString(" → ")} is empty")
        }
        return value as Map<String, Any?>
    }

    private fun assertFields(model: KSerializer<*>, row: Map<String, Any?>) {
        assertEquals(row.keys.sorted(), model.descriptor.elementNames.sorted(), model.descriptor.serialName.substringAfterLast('.'))
    }

    @Test
    fun theAppsModelsHaveExactlyTheFieldsOfTheContractsRows() {
        val search = example("/foods/search", "200")
        val detail = example("/foods/{id}", "200")
        val fdc = example("/barcodes/{gtin}", "200", "fdc_branded")
        val off = example("/barcodes/{gtin}", "200", "off")
        val manifest = example("/packs/manifest", "200")

        assertFields(ApiSearchResponse.serializer(), row(search))
        assertFields(ApiFood.serializer(), row(search, "foods"))
        assertFields(ApiFoodDetail.serializer(), row(detail))
        assertFields(ApiFood.serializer(), row(detail, "food"))
        assertFields(ApiFood.serializer(), row(detail, "pair_foods"))
        assertFields(ApiFoodPortion.serializer(), row(detail, "food_portion"))
        assertFields(ApiFoodAlias.serializer(), row(detail, "food_alias"))
        assertFields(ApiRawCookedPair.serializer(), row(detail, "raw_cooked_pair"))
        assertFields(ApiBarcodeResponse.serializer(), row(fdc))
        assertFields(ApiBarcodeResponse.serializer(), row(off))
        assertFields(ApiBrandedServing.serializer(), row(fdc, "food", "branded_serving"))
        assertFields(ApiFoodBarcode.serializer(), row(fdc, "food", "food_barcode"))
        assertFields(ApiOffProduct.serializer(), row(off, "off_product"))
        assertFields(ApiError.serializer(), row(example("/barcodes/{gtin}", "404")))
        assertFields(ApiStatus.serializer(), row(example("/status", "200")))
        assertFields(PackManifest.serializer(), row(manifest))
        assertFields(PackEntry.serializer(), row(manifest, "packs"))
    }

    @Suppress("UNCHECKED_CAST")
    private fun parameter(path: String, name: String): Map<String, Any?> =
        (get(path)["parameters"] as List<Map<String, Any?>>).firstOrNull { it["name"] == name }?.at("schema")
            ?: fail("$path has no parameter $name")

    @Test
    fun thePathsAndLimitsOfTheClientAreTheContracts() {
        // FoodApi builds exactly these paths.
        for (path in listOf("/foods/search", "/foods/{id}", "/barcodes/{gtin}", "/packs/manifest", "/packs/{name}/{version}.sqlite.gz")) get(path)
        assertEquals(FoodApi.BASE + "/status", AppHttp.STATUS_PATH)
        assertEquals(FoodApi.MIN_QUERY_LENGTH, parameter("/foods/search", "q")["minLength"])
        assertEquals(FoodApi.MAX_QUERY_LENGTH, parameter("/foods/search", "q")["maxLength"])
        assertEquals(FoodApi.MAX_LIMIT, parameter("/foods/search", "limit")["maximum"])
        assertEquals(listOf("en", "ru"), parameter("/foods/search", "lang")["enum"])
        // The digits a barcode request may carry (BarcodeLookupService sends 8 or 12 to 14 of them).
        val gtin = parameter("/barcodes/{gtin}", "gtin")["pattern"] as String
        for (digits in listOf("96385074", "041143051603", "4006381333931", "00041143051603")) {
            assertTrue(Regex(gtin).matches(digits), "$digits does not match $gtin")
        }
        // The manifest example's path is the download path of the contract.
        val entry = Json.decodeFromString(PackManifest.serializer(), ApiExamples.MANIFEST).packs.single()
        assertEquals("${FoodApi.BASE}/packs/${entry.name}/${entry.version}.sqlite.gz", entry.path)
    }
}
