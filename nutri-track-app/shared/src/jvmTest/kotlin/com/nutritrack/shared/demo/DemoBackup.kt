package com.nutritrack.shared.demo

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.rawcooked.WeighedAs
import com.nutritrack.shared.food.search.FoodSearchResult
import com.nutritrack.shared.food.source.FoodSearchState
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.net.platformHttp
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.recipe.RecipeVersion
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/**
 * Writes a backup with two made-up weeks for the store screenshots: `./gradlew :shared:demoBackup` with a server that has
 * the USDA foods (`-PdemoServer=<address>`, default the local one). The file is restored in the app like any backup, so
 * the release build needs no test hook. Every number comes from the server's foods and the app's own calculations;
 * only the amounts and the names of the dishes are made up.
 *
 * Arguments: language (en, ru), output file, server address.
 */
fun main(args: Array<String>) {
    val (lang, output) = args
    DemoBackup(args.getOrElse(2) { "http://localhost:8080" }, lang).write(File(output))
}

private class DemoBackup(server: String, private val lang: String) {
    private val zone = TimeZone.currentSystemDefault()
    private val today = Clock.System.now().toLocalDateTime(zone).date
    private val clock = MutableClock(Clock.System.now())
    private val ru = lang == "ru"

    private val app: NutriCore = platformHttp().let { http ->
        val access = ServerAccess(ServerConfig(server, "demo"), http.engine, "no-packs", { _: String -> error("no packs") as SqlDriver }, http.closeConnections)
        NutriCore(createDatabase(inMemoryDriver()), access, clock, { zone })
    }

    private fun text(en: String, ruText: String) = if (ru) ruText else en

    /** The first reference food the server finds for [query]; its name must contain [name], so a surprise is an error. */
    private fun food(query: String, name: String): Long = runBlocking {
        val state = app.foodSearch.search(query, "en", 30).first { it.server != FoodSearchState.Server.LOADING }
        val hit = state.results.firstOrNull { it.type == FoodSearchResult.Type.REFERENCE_FOOD && it.brand == null && it.name.contains(name, ignoreCase = true) }
            ?: error("\"$query\": nothing named \"$name\" among ${state.results.map { it.name }}")
        check(app.cacheFood(hit.id)) { "${hit.name} could not be loaded" }
        println("$query -> ${hit.name}")
        hit.id
    }

    private fun at(date: LocalDate, hour: Int, minute: Int = 0) {
        clock.instant = date.atTime(LocalTime(hour, minute)).toInstant(zone)
    }

    private fun dish(name: String, cookware: Long, scale: Double, vararg ingredients: Pair<Long, Double>): RecipeVersion {
        app.recipes.start(name)
        ingredients.forEach { (food, grams) -> app.recipes.addIngredient(food, grams) }
        app.recipes.finishIngredients()
        app.recipes.chooseCookware(cookware)
        return requireNotNull(app.recipes.finishCooking(scale))
    }

    private fun again(dish: RecipeVersion, scale: Double): RecipeVersion {
        app.recipes.cookAgain(dish.recipeId)
        app.recipes.finishIngredients()
        dish.cookwareId?.let(app.recipes::chooseCookware)
        return requireNotNull(app.recipes.finishCooking(scale))
    }

    private fun weighed(food: Long, grams: Double, state: WeighedAs, meal: Meal, date: LocalDate) {
        val conversion = app.diary.weighed(food, grams, state)
        if (conversion != null) app.diary.logWeighed(conversion, meal, date) else app.diary.logFood(food, grams, meal, date)
    }

    fun write(output: File) {
        app.profiles.setLanguage(lang)
        val oats = food("oats dry", "oats")
        val milk = food("milk 2%", "milk")
        val banana = food("banana raw", "Banana, raw")
        val eggs = food("egg whole boiled", "egg")
        val bread = food("bread rye", "rye")
        val buckwheat = food("buckwheat groats roasted dry", "roasted, dry")
        val chicken = food("chicken breast raw", "chicken")
        val onion = food("onions raw", "onion")
        val carrot = food("carrots raw", "carrot")
        val oil = food("olive oil", "oil")
        val potato = food("potatoes raw flesh", "potato")
        val rice = food("rice white long-grain regular raw", "regular, raw")
        val salmon = food("salmon atlantic cooked", "salmon")
        val tomato = food("tomatoes raw", "tomato")
        val cucumber = food("cucumber raw", "cucumber")
        val yogurt = food("yogurt greek plain", "yogurt")
        val apple = food("apple raw", "apple")
        val almonds = food("almonds", "almond")

        app.goals.save(DailyGoals(kcal = 2100.0, typedProtein = 120.0, typedFat = 70.0, typedCarbs = 240.0))
        val first = today.minus(DatePeriod(days = 13))
        at(first, 7)
        val pot = app.recipes.addCookware(text("Big pot", "Большая кастрюля"), 1240.0)
        app.recipes.addCookware(text("Frying pan", "Сковорода"), 860.0)
        at(first, 11)
        var buckwheatDish = dish(text("Buckwheat with chicken", "Гречка с курицей"), pot, 2985.0,
            buckwheat to 400.0, chicken to 650.0, onion to 150.0, carrot to 160.0, oil to 30.0)
        at(first.minus(DatePeriod(days = -3)), 17)
        var soup = dish(text("Vegetable soup", "Овощной суп"), pot, 3710.0,
            potato to 600.0, carrot to 200.0, onion to 150.0, tomato to 300.0, oil to 25.0)

        for (n in 0..13) {
            val date = first.minus(DatePeriod(days = -n))
            val day = n % 7
            // A new pot of each dish in the second week.
            if (n == 7) at(date, 11).also { buckwheatDish = again(buckwheatDish, 2950.0) }
            if (n == 10) at(date, 11).also { soup = again(soup, 3660.0) }
            at(date, 8, 10)
            if (day % 3 != 2) {
                app.diary.logFood(oats, 60.0 + 5 * (day % 2), Meal.BREAKFAST, date)
                app.diary.logFood(milk, 200.0, Meal.BREAKFAST, date)
                app.diary.logFood(banana, 118.0, Meal.BREAKFAST, date)
            } else {
                app.diary.logFood(eggs, 110.0, Meal.BREAKFAST, date)
                app.diary.logFood(bread, 64.0, Meal.BREAKFAST, date)
            }
            at(date, 13, 20)
            val ofSoup = day >= 3 && day % 2 == 1
            app.recipes.log(RecipeService.cooked(if (ofSoup) soup else buckwheatDish, if (ofSoup) 420.0 else 350.0 - 10 * day), Meal.LUNCH, date)
            app.diary.logFood(cucumber, 90.0, Meal.LUNCH, date)
            // Today is still going on: no dinner yet.
            if (date == today) continue
            at(date, 16, 30)
            if (day % 2 == 0) app.diary.logFood(apple, 180.0, Meal.SNACK, date) else app.diary.logFood(almonds, 30.0, Meal.SNACK, date)
            app.diary.logFood(yogurt, 170.0, Meal.SNACK, date)
            at(date, 19, 15)
            weighed(rice, 75.0, WeighedAs.RAW, Meal.DINNER, date)
            app.diary.logFood(salmon, 140.0 + 10 * (day % 3), Meal.DINNER, date)
            app.diary.logFood(tomato, 120.0, Meal.DINNER, date)
        }
        at(today, 14)
        app.diary.saveMeal(first, Meal.BREAKFAST, text("Usual breakfast", "Обычный завтрак"))
        val preview = app.backup.currentPreview()
        output.absoluteFile.parentFile.mkdirs()
        output.writeText(app.backup.exportJson())
        println("$output: ${preview.entries} entries, ${preview.recipes} recipes")
    }
}
