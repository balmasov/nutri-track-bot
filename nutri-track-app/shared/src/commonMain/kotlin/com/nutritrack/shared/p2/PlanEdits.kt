package com.nutritrack.shared.p2

import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.p2.envelope.Macros
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDay
import com.nutritrack.shared.p2.envelope.PlanDish
import com.nutritrack.shared.p2.envelope.PlanMeal
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * The plan editor's operations (UX 3.10, MVP subset) on a plan body: pure functions, so the screen and the tests
 * see the same rules. A meal holds dishes or targets, never both; an empty meal is left out of the body.
 */
object PlanEdits {
    /** At most this many dishes per meal: 14 days of full meals stay far below one envelope. */
    const val MAX_DISHES = 30
    const val MAX_NAME = 100
    const val MAX_DISH_NAME = 200
    const val MAX_GRAMS = 5000.0

    /** An empty plan of [days] days. */
    fun empty(planId: String, name: String, startDate: LocalDate, days: Int): PlanBody =
        PlanBody(planId, 1, name.take(MAX_NAME), startDate.toString(), (1..days.coerceIn(1, PlanBody.MAX_DAYS)).map { PlanDay(it) })

    fun PlanBody.start(): LocalDate = LocalDate.parse(startDate)

    fun PlanBody.dateOf(day: Int): LocalDate = start().plus(DatePeriod(days = day - 1))

    /** The plan day on [date], or null when the plan does not cover it. */
    fun PlanBody.dayOn(date: LocalDate): PlanDay? {
        val start = runCatching { start() }.getOrNull() ?: return null
        val n = (date.toEpochDays() - start.toEpochDays()).toInt() + 1
        return days.firstOrNull { it.day == n }
    }

    fun PlanBody.lastDate(): LocalDate = dateOf(days.size)

    fun PlanBody.day(day: Int): PlanDay = days.firstOrNull { it.day == day } ?: PlanDay(day)

    fun PlanDay.meal(meal: Meal): PlanMeal? = meals.firstOrNull { it.meal == meal.dbValue }

    /** What the dishes of a day add up to: a value is known when at least one dish has it. */
    fun PlanDay.planned(): Macros = sum(meals.flatMap { it.dishes })

    fun PlanMeal.planned(): Macros = sum(dishes)

    fun PlanDish.macros(): Macros {
        val f = grams / 100.0
        return Macros(per100g.kcal?.times(f), per100g.protein?.times(f), per100g.fat?.times(f), per100g.carbs?.times(f))
    }

    private fun sum(dishes: List<PlanDish>): Macros {
        val each = dishes.map { it.macros() }
        fun total(value: (Macros) -> Double?): Double? = each.mapNotNull(value).takeIf { it.isNotEmpty() }?.sum()
        return Macros(total { it.kcal }, total { it.protein }, total { it.fat }, total { it.carbs })
    }

    val Macros.isEmpty: Boolean get() = kcal == null && protein == null && fat == null && carbs == null

    fun PlanBody.withName(name: String) = copy(name = name.take(MAX_NAME))

    fun PlanBody.withStart(date: LocalDate) = copy(startDate = date.toString())

    /** Grows or shrinks the plan to [count] days (1–14); days past the end are dropped. */
    fun PlanBody.withDays(count: Int): PlanBody {
        val n = count.coerceIn(1, PlanBody.MAX_DAYS)
        return copy(days = (1..n).map { day(it) })
    }

    fun PlanBody.withDayTargets(day: Int, targets: Macros?) = editDay(day) { it.copy(targets = targets?.takeUnless { t -> t.isEmpty }) }

    fun PlanBody.addDish(day: Int, meal: Meal, dish: PlanDish) = editMeal(day, meal) { m ->
        val dishes = if (m?.kind == PlanBody.DISHES) m.dishes else emptyList()
        if (dishes.size >= MAX_DISHES) m else PlanMeal(meal.dbValue, PlanBody.DISHES, dishes + dish.clean())
    }

    fun PlanBody.setGrams(day: Int, meal: Meal, index: Int, grams: Double) = editMeal(day, meal) { m ->
        m?.copy(dishes = m.dishes.mapIndexed { i, d -> if (i == index) d.copy(grams = grams.coerceIn(0.1, MAX_GRAMS)) else d })
    }

    fun PlanBody.removeDish(day: Int, meal: Meal, index: Int) = editMeal(day, meal) { m ->
        m?.copy(dishes = m.dishes.filterIndexed { i, _ -> i != index })
    }

    /** Makes the meal a targets meal (its dishes go); null targets empty the meal. */
    fun PlanBody.setMealTargets(day: Int, meal: Meal, targets: Macros?) = editMeal(day, meal) {
        targets?.takeUnless { t -> t.isEmpty }?.let { t -> PlanMeal(meal.dbValue, PlanBody.TARGETS, targets = t) }
    }

    fun PlanBody.clearMeal(day: Int, meal: Meal) = editMeal(day, meal) { null }

    /**
     * Copies a day to other days of the plan, "Add to them" (UX 3.10): dishes are added to the dishes already there
     * (or fill an empty meal), targets fill only an empty meal, the day's targets only a day without them. A meal
     * that holds targets keeps them: a meal is never dishes and targets at once.
     */
    fun PlanBody.copyDay(from: Int, to: Collection<Int>): PlanBody {
        val source = day(from)
        var result = this
        for (target in to.filter { it != from && it in 1..days.size }) {
            result = result.editDay(target) { d ->
                var meals = d.meals
                for (m in source.meals) {
                    val existing = meals.firstOrNull { it.meal == m.meal }
                    val merged = when {
                        existing == null -> m
                        m.kind == PlanBody.DISHES && existing.kind == PlanBody.DISHES ->
                            existing.copy(dishes = (existing.dishes + m.dishes).take(MAX_DISHES))
                        else -> existing
                    }
                    meals = meals.filter { it.meal != m.meal } + merged
                }
                d.copy(targets = d.targets ?: source.targets, meals = ordered(meals))
            }
        }
        return result
    }

    private fun PlanBody.editDay(day: Int, edit: (PlanDay) -> PlanDay): PlanBody =
        copy(days = days.map { if (it.day == day) edit(it) else it })

    private fun PlanBody.editMeal(day: Int, meal: Meal, edit: (PlanMeal?) -> PlanMeal?): PlanBody = editDay(day) { d ->
        val changed = edit(d.meal(meal))?.takeUnless { it.kind == PlanBody.DISHES && it.dishes.isEmpty() }
        d.copy(meals = ordered(d.meals.filter { it.meal != meal.dbValue } + listOfNotNull(changed)))
    }

    private fun ordered(meals: List<PlanMeal>) = meals.sortedBy { m -> Meal.entries.indexOfFirst { it.dbValue == m.meal } }

    private fun PlanDish.clean() = copy(name = name.take(MAX_DISH_NAME), grams = grams.coerceIn(0.1, MAX_GRAMS))

    /**
     * A plan as it arrived from a coach, made safe to keep and show: null when it is not a plan this app can use
     * (no days, more than 14, a bad date), otherwise with unknown meals and kinds, bad numbers and overlong texts
     * dropped or cut.
     */
    fun sanitize(body: PlanBody): PlanBody? {
        runCatching { LocalDate.parse(body.startDate) }.getOrNull() ?: return null
        if (body.days.isEmpty() || body.days.size > PlanBody.MAX_DAYS || body.version < 1) return null
        val meals = Meal.entries.map { it.dbValue }.toSet()
        fun ok(v: Double?) = v?.takeIf { it.isFinite() && it >= 0 && it < 100_000 }
        fun Macros.clean() = Macros(ok(kcal), ok(protein), ok(fat), ok(carbs)).takeUnless { it.isEmpty }
        val days = (1..body.days.size).map { n ->
            val d = body.days.firstOrNull { it.day == n } ?: PlanDay(n)
            PlanDay(
                day = n,
                targets = d.targets?.clean(),
                meals = ordered(
                    d.meals.filter { it.meal in meals }.distinctBy { it.meal }.mapNotNull { m ->
                        when (m.kind) {
                            PlanBody.DISHES -> m.dishes.filter { it.grams.isFinite() && it.grams > 0 && it.grams <= MAX_GRAMS && it.name.isNotBlank() }
                                .take(MAX_DISHES)
                                .map { PlanDish(it.name.take(MAX_DISH_NAME), it.grams, Macros(ok(it.per100g.kcal), ok(it.per100g.protein), ok(it.per100g.fat), ok(it.per100g.carbs))) }
                                .takeIf { it.isNotEmpty() }?.let { PlanMeal(m.meal, PlanBody.DISHES, it) }
                            PlanBody.TARGETS -> m.targets?.clean()?.let { PlanMeal(m.meal, PlanBody.TARGETS, targets = it) }
                            else -> null
                        }
                    },
                ),
            )
        }
        return body.copy(name = body.name.take(MAX_NAME), days = days)
    }
}
