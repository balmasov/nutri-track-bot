package com.nutritrack.shared.food.product

/**
 * What a diary entry logs: a food of the `food` table (FDC, user products) or an Open Food Facts product,
 * which stays in `off_product` (ODbL, never copied into `food`). Encoded as the food id (`123`) or
 * `o<code>` (`o41143051603`).
 */
sealed interface ProductRef {
    fun encode(): String

    data class Food(val foodId: Long) : ProductRef {
        override fun encode(): String = foodId.toString()
    }

    data class Off(val code: String) : ProductRef {
        init {
            require(OFF_CODE.matches(code)) { "Not a normalized barcode: $code" }
        }

        override fun encode(): String = "o$code"
    }

    companion object {
        val OFF_CODE = Regex("[1-9]\\d{0,13}")

        fun food(foodId: Long): ProductRef = Food(foodId)
        fun off(code: String): ProductRef = Off(code)

        fun decode(text: String?): ProductRef? {
            if (text.isNullOrEmpty()) return null
            if (text[0] == 'o') {
                val code = text.substring(1)
                return if (OFF_CODE.matches(code)) Off(code) else null
            }
            return text.toLongOrNull()?.let(::Food)
        }
    }
}
