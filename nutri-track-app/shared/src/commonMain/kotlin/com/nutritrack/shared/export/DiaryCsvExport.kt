package com.nutritrack.shared.export

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.diary.profile.ProfileRepository
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Instant

/**
 * Export CSV (U19, UX foundation 3.12): the diary entries of a date range as one CSV file, to share with any
 * spreadsheet app. The format is the bot's `/export` diary table: UTF-8 with a BOM (so Excel shows Cyrillic), comma
 * separated, CRLF, a header row with English column names, numbers with a dot. An unknown value is an empty cell,
 * never 0. Everything comes from the entries' snapshots, so the file shows what the diary shows. The app adds four
 * columns at the end that the bot's table does not have: how a food logged by dry/raw or cooked weight was weighed,
 * and `ml`, the amount of a product measured by volume (its `grams` and `ounces` cells are empty: its weight is
 * unknown, and a millilitre is not a gram).
 */
class DiaryCsvExport(private val database: NutriDatabase, private val profiles: ProfileRepository) {
    /** [bytes] is the file; [rows] the number of entries in it (0: header only). */
    class File(val name: String, val bytes: ByteArray, val rows: Int)

    /** How many entries [export] would write. */
    fun count(from: LocalDate, to: LocalDate): Long =
        database.diaryQueries.countEntriesBetween(from.toString(), to.toString()).executeAsOne()

    /** The day of the first entry; null with an empty diary. */
    fun firstDay(): LocalDate? =
        database.diaryQueries.firstEntryDay().executeAsOneOrNull()?.first?.let(LocalDate::parse)

    /**
     * @param quickAddName how the file names a quick add ("Quick add" / "Быстрое добавление"): the diary stores a
     *                     fixed English text and shows it translated
     */
    fun export(from: LocalDate, to: LocalDate, quickAddName: String): File {
        require(from <= to) { "The range starts after it ends: $from > $to" }
        val profile = profiles.get()
        val ounces = profile.displayUnit == DisplayUnit.OZ
        val rows = database.diaryQueries.exportEntries(from.toString(), to.toString()).executeAsList()
        val text = StringBuilder()
        text.line(columns(ounces))
        for (row in rows) {
            val time = Instant.fromEpochMilliseconds(row.created_at).toLocalDateTime(profile.zone).time
            val quickAdd = row.food_id == null && row.off_code == null && row.recipe_id == null &&
                row.grams == null && row.servings == null && row.description == DiaryService.QUICK_ADD_DESCRIPTION
            val type = when {
                row.recipe_id != null -> "recipe"
                quickAdd -> "quick_add"
                row.off_code != null -> "off_product"
                else -> "food"
            }
            val cells = buildList {
                add(row.local_date)
                add("${two(time.hour)}:${two(time.minute)}")
                add(row.meal)
                add(if (quickAdd) quickAddName else row.description)
                add(type)
                val ml = row.amount_unit == Units.ML
                val grams = row.grams.takeUnless { ml }
                add(number(grams))
                if (ounces) add(number(grams?.let(Units::gramsToOunces)))
                add(number(row.servings))
                add(number(row.kcal))
                add(number(row.protein))
                add(number(row.fat))
                add(number(row.carbs))
                add(row.source)
                add(row.food_id?.toString().orEmpty())
                add(row.off_code.orEmpty())
                add(row.recipe_id?.toString().orEmpty())
                add(row.version_no?.toString().orEmpty())
                add(row.id.toString())
                add(row.weighed_as.orEmpty())
                add(number(row.other_grams))
                add(number(row.yield_factor))
                add(row.yield_source.orEmpty())
                add(number(row.grams.takeIf { ml }))
            }
            text.line(cells)
        }
        return File(fileName(from, to), (BOM + text).encodeToByteArray(), rows.size)
    }

    private fun StringBuilder.line(cells: List<String>) {
        cells.joinTo(this, ",") { escape(it) }
        append("\r\n")
    }

    companion object {
        private const val BOM = "﻿"

        fun columns(ounces: Boolean): List<String> = buildList {
            addAll(listOf("date", "time", "meal", "item", "type", "grams"))
            if (ounces) add("ounces")
            addAll(listOf("servings", "kcal", "protein_g", "fat_g", "carbs_g", "source", "food_id", "off_code",
                "recipe_id", "recipe_version", "entry_id"))
            // A food logged by its dry/raw or cooked weight: the state of "grams", the other state's grams, the
            // factor (cooked / raw weight) and where it came from. Added at the end, so older readers keep working.
            addAll(listOf("weighed_as", "other_state_grams", "yield_factor", "yield_source"))
            // A product measured by volume (migration 6): its amount in millilitres; "grams" stays empty.
            add("ml")
        }

        fun fileName(from: LocalDate, to: LocalDate): String =
            if (from == to) "nutritrack-diary-$from.csv" else "nutritrack-diary-$from-to-$to.csv"

        /** RFC 4180: a cell with a comma, a quote or a line break is quoted, and its quotes doubled. */
        internal fun escape(cell: String): String =
            if (cell.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell

        /** At most two decimals, a dot, no grouping, no trailing zeros; null (unknown) is an empty cell. */
        internal fun number(value: Double?): String {
            if (value == null) return ""
            val hundredths = (value * 100).roundToLong()
            val sign = if (hundredths < 0) "-" else ""
            val whole = abs(hundredths) / 100
            val fraction = (abs(hundredths) % 100).toString().padStart(2, '0').trimEnd('0')
            return if (fraction.isEmpty()) "$sign$whole" else "$sign$whole.$fraction"
        }

        private fun two(value: Int) = value.toString().padStart(2, '0')
    }
}
