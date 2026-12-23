package com.nutritrack.shared.data

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Off_product
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Open Food Facts products on the device (`off_product`: the off_us pack and barcode answers of our server) and
 * the log of barcode lookups (`barcode_request`).
 */
class OffProductRepository(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.offQueries

    fun find(code: String): OffProduct? = q.offProduct(code).executeAsOneOrNull()?.let {
        OffProduct(
            it.code, it.product_name, it.brands,
            Nutrients(it.kcal_100g, it.protein_100g, it.fat_100g, it.carbs_100g, it.fiber_100g, it.sugars_100g,
                it.sodium_mg_100g),
            it.serving_size, it.serving_quantity, it.countries_tags, it.last_modified_t, it.origin, it.package_quantity,
            direct = db.offDirectQueries.isDirect(code).executeAsOne(),
        )
    }

    /**
     * Stores a product the phone read from Open Food Facts itself (`DirectLookup`) and marks it as such.
     *
     * @return the product as it is on the phone now
     */
    fun storeDirect(product: OffProduct): OffProduct {
        val kcal = requireNotNull(product.per100.kcal) { "An Open Food Facts product without energy is never stored" }
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            q.upsertOffProduct(
                Off_product(
                    product.code, product.productName, product.brands, kcal, product.per100.protein, product.per100.fat,
                    product.per100.carbs, product.per100.fiber, product.per100.sugars, product.per100.sodiumMg,
                    product.servingSize, product.servingQuantity, product.countriesTags, product.lastModifiedT, product.origin,
                    product.packageQuantity, now,
                ),
            )
            db.offDirectQueries.markDirect(product.code, now)
        }
        return product.copy(direct = true)
    }

    fun upsert(products: List<OffProduct>) {
        val now = clock.now().toEpochMilliseconds()
        db.transaction {
            for (p in products) {
                val kcal = p.per100.kcal ?: continue // OFF products without energy are never stored
                q.upsertOffProduct(
                    Off_product(
                        p.code, p.productName, p.brands, kcal, p.per100.protein, p.per100.fat, p.per100.carbs,
                        p.per100.fiber, p.per100.sugars, p.per100.sodiumMg, p.servingSize, p.servingQuantity,
                        p.countriesTags, p.lastModifiedT, p.origin, p.packageQuantity, now,
                    ),
                )
            }
        }
    }

    /** Counts a lookup of [gtin]; returns when our server last said that no source knows it (null: never). */
    fun recordRequest(gtin: String): Instant? = db.transactionWithResult {
        val now = clock.now().toEpochMilliseconds()
        val existing = q.barcodeRequest(gtin).executeAsOneOrNull()
        if (existing == null) {
            q.insertBarcodeRequest(gtin, now)
            null
        } else {
            q.countBarcodeRequest(now, gtin)
            existing.server_unknown_at?.let(Instant::fromEpochMilliseconds)
        }
    }

    /** Our server knows no product for [gtin]: it is not asked again for a while. */
    fun markServerUnknown(gtin: String) {
        q.markServerUnknown(clock.now().toEpochMilliseconds(), gtin)
    }
}
