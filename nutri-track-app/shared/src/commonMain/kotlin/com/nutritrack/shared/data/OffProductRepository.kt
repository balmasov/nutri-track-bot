package com.nutritrack.shared.data

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Off_product
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.OffProduct
import kotlin.time.Clock
import kotlin.time.Instant

/** Open Food Facts products cached on the device (`off_product`) and barcode lookups (`barcode_request`). */
class OffProductRepository(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.offQueries

    fun find(code: String): OffProduct? = q.offProduct(code).executeAsOneOrNull()?.let {
        OffProduct(
            it.code, it.product_name, it.brands,
            Nutrients(it.kcal_100g, it.protein_100g, it.fat_100g, it.carbs_100g, it.fiber_100g, it.sugars_100g,
                it.sodium_mg_100g),
            it.serving_size, it.serving_quantity, it.countries_tags, it.last_modified_t, it.origin, it.package_quantity,
        )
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

    /** Counts a lookup of [gtin]; returns when Open Food Facts was last asked live for it (null: never). */
    fun recordRequest(gtin: String): Instant? = db.transactionWithResult {
        val now = clock.now().toEpochMilliseconds()
        val existing = q.barcodeRequest(gtin).executeAsOneOrNull()
        if (existing == null) {
            q.insertBarcodeRequest(gtin, now)
            null
        } else {
            q.countBarcodeRequest(now, gtin)
            existing.off_live_checked_at?.let(Instant::fromEpochMilliseconds)
        }
    }

    fun markLiveChecked(gtin: String) {
        q.markLiveChecked(clock.now().toEpochMilliseconds(), gtin)
    }
}
