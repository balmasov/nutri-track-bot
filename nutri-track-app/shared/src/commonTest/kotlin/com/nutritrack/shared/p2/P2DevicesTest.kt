package com.nutritrack.shared.p2

import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.barcode.BarcodeLookupService.FoundUserProduct
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.diary.input.ParsedInput
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.product.ProductRef
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.label.LabelInput
import com.nutritrack.shared.label.ServingInput
import com.nutritrack.shared.p2.envelope.AccessLevel
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.recipe.RecipeService
import com.nutritrack.shared.support.FakeRelay
import com.nutritrack.shared.support.Fixtures
import com.nutritrack.shared.support.MutableClock
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/** Device sync (P2-DESIGN.md §7): linking, one diary on several phones, removing. */
class P2DevicesTest {
    private val relay = FakeRelay()
    private val clock = MutableClock(Instant.parse("2026-12-16T17:00:00Z"))
    private val today = LocalDate(2026, 12, 16)
    private val yesterday = today.minus(DatePeriod(days = 1))

    private fun phone(foods: Boolean = true): NutriCore =
        NutriCore(createDatabase(inMemoryDriver()), relay.access(), clock, { TimeZone.of("America/New_York") }, seedVault = MemorySeedVault())
            .also { if (foods) Fixtures.seed(it) }

    private val NutriCore.id get() = p2.identity.state()!!.deviceId

    private suspend fun NutriCore.shownCode(): String = assertIs<P2Devices.Code.Ready>(p2.devices.showCode()).text

    /** [new] shows its code, [old] scans it. */
    private suspend fun link(old: NutriCore, new: NutriCore, name: String = "Tablet", from: LocalDate? = null) {
        val scanned = assertIs<P2Devices.Scanned.Ok>(old.p2.devices.scanned(new.shownCode()))
        assertEquals(P2Devices.Linked.Done, old.p2.devices.link(scanned.code, name, "Phone", from))
        new.p2.sync.poll()
        old.p2.sync.poll()
    }

    private suspend fun syncAll(vararg phones: NutriCore) = repeat(2) {
        clock.advance(1.minutes)
        phones.forEach { it.p2.sync.poll() }
    }

    private fun NutriCore.eat(kcal: Double, date: LocalDate = today): DiaryEntry =
        diary.logQuickAdd(ParsedInput.QuickAdd(kcal, 20.0, 10.0, 30.0), Meal.LUNCH, date).entries.single()

    private fun NutriCore.kcal(date: LocalDate = today) = diary.day(date).map { it.kcal }.sortedBy { it }

    /** Every kind of row that is synced. */
    private fun NutriCore.fill() {
        goals.save(DailyGoals.grams(2000.0, 140.0, 70.0, 200.0))
        diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH, yesterday)
        val trailMix = assertIs<UserProductService.Saved>(userProducts.submit(UserProductService.LabelProduct(
            gtin = "0012345678905", name = "Trail mix", serving = ServingInput.Serving(40.0, "g", "1/4 cup (40g)"),
            basis = UserProductService.Basis.PER_SERVING, values = LabelInput.Values(200.0, 12.0, 18.0, 6.0),
        )))
        diary.logProduct(assertNotNull(catalog.find(ProductRef.food(trailMix.foodId))), 40.0, null, Meal.SNACK)
        diary.saveMeal(yesterday, Meal.LUNCH, "Rice lunch")
        recipes.start("Buckwheat with chicken")
        recipes.addIngredient(Fixtures.BUCKWHEAT_DRY, 200.0)
        recipes.addIngredient(Fixtures.CHICKEN_RAW, 400.0)
        recipes.finishIngredients()
        recipes.chooseCookware(recipes.addCookware("Big pot", 1250.0))
        val pot = assertNotNull(recipes.finishCooking(2850.0))
        recipes.log(RecipeService.cooked(pot, 300.0), Meal.DINNER)
        yields.target(Fixtures.BUCKWHEAT_DRY)?.let { yields.saveManual(it, 2.5) }
        recipes.start("Soup") // still cooking: stays on its phone
        recipes.addIngredient(Fixtures.SALMON_RAW, 300.0)
    }

    @Test
    fun aNewPhoneGetsEverythingAndBothHaveOneDiary() = runTest {
        val old = phone().also { it.fill() }
        // The new phone was installed today: it does not know the foods yet.
        val new = phone(foods = false)
        new.eat(111.0)
        link(old, new)

        assertEquals(listOf("Tablet"), old.p2.devices.devices().map { it.name })
        assertEquals(listOf("Phone"), new.p2.devices.devices().map { it.name })
        assertEquals("Tablet", new.p2.devices.ownName())

        for (date in listOf(yesterday, today)) {
            assertEquals(old.diary.day(date).map { Triple(it.description, it.grams, it.kcal) }.toSet(),
                new.diary.day(date).map { Triple(it.description, it.grams, it.kcal) }.toSet())
        }
        assertTrue(old.diary.day(today).any { it.kcal == 111.0 }, "the new phone's own entry came over")
        assertEquals(old.goals.get(), new.goals.get())
        assertEquals(old.diary.savedMeals().map { it.name }, new.diary.savedMeals().map { it.name })
        assertEquals(old.recipes.cookware().map { it.name to it.tareGrams }, new.recipes.cookware().map { it.name to it.tareGrams })
        val recipe = new.recipes.recipes().single()
        assertEquals("Buckwheat with chicken", recipe.recipe.name)
        assertEquals(old.recipes.recipes().single().latest.per100Cooked, recipe.latest.per100Cooked)
        assertEquals(listOf(200.0, 400.0), new.recipes.ingredients(recipe.latest.id).map { it.grams })
        assertNull(new.recipes.current(), "a dish that is still cooking stays on its phone")
        assertIs<FoundUserProduct>(new.barcodes.lookup("012345678905"))
        val dry = assertNotNull(new.yields.target(new.recipes.ingredients(recipe.latest.id).first().foodId))
        assertEquals(2.5, new.yields.factor(dry)?.factor)
        // The recipe works there: a portion can be logged from it.
        new.recipes.log(RecipeService.cooked(recipe.latest, 100.0), Meal.SNACK)
        syncAll(new, old)
        assertEquals(new.diary.day(today).size, old.diary.day(today).size)
    }

    @Test
    fun theDiaryHasTheSameOrderOnBothPhones() = runTest {
        val (old, new, third) = List(3) { phone() }
        val rice = old.diary.logFood(Fixtures.RICE_COOKED, 180.0, Meal.LUNCH).entries.single()
        clock.advance(1.minutes)
        // Logged together, like a copied meal: one instant for all of them.
        val together = listOf(500.0, 100.0, 400.0, 200.0, 300.0)
        together.forEach { old.eat(it) }
        clock.advance(1.minutes)
        new.eat(700.0)
        clock.advance(1.minutes)
        old.diary.logFood(Fixtures.BUCKWHEAT_DRY, 60.0, Meal.LUNCH)
        link(old, new)
        // Changed last, but still eaten first.
        old.diary.changeGrams(rice.id, 200.0)
        syncAll(old, new)
        link(old, third, "Old phone")
        syncAll(old, new, third)

        val order = old.diary.day(today).map { it.kcal }
        assertEquals(together + 700.0, order.subList(1, 7))
        for (other in listOf(new, third)) {
            assertEquals(order, other.diary.day(today).map { it.kcal })
            assertEquals(old.diary.recent().map { it.description }, other.diary.recent().map { it.description })
        }
    }

    @Test
    fun onlyChangesTravelAndNothingEchoes() = runTest {
        val (old, new) = phone() to phone()
        old.eat(450.0)
        link(old, new)
        syncAll(old, new)
        relay.seen.clear()
        syncAll(old, new)
        assertEquals(0, relay.seen.count { it.method == "POST" && it.path.endsWith("/messages") }, "nothing changed, nothing is sent")

        val entry = old.eat(300.0)
        syncAll(old, new)
        assertEquals(listOf(300.0, 450.0), new.kcal())
        assertEquals(1, relay.seen.count { it.method == "POST" && it.path.endsWith("/messages") }, "one message, no answer")

        old.diary.delete(entry.id)
        syncAll(old, new)
        assertEquals(listOf(450.0), new.kcal())
    }

    @Test
    fun theLaterChangeWinsWhateverArrivesFirst() = runTest {
        val (old, new) = phone() to phone()
        val food = old.diary.logFood(Fixtures.RICE_COOKED, 100.0, Meal.LUNCH).entries.single()
        link(old, new)
        val there = new.diary.day(today).single()

        clock.advance(5.minutes)
        old.diary.changeGrams(food.id, 150.0)
        old.p2.sync.poll() // sent, not yet read by the new phone
        clock.advance(5.minutes)
        new.diary.changeGrams(there.id, 200.0)
        syncAll(new, old)
        assertEquals(200.0, old.diary.day(today).single().grams)
        assertEquals(200.0, new.diary.day(today).single().grams)

        // Deleted on one, changed later on the other: the change is the later word.
        old.diary.delete(food.id)
        old.p2.sync.poll()
        clock.advance(5.minutes)
        new.diary.changeMeal(there.id, Meal.DINNER)
        syncAll(new, old)
        assertEquals(old.diary.day(today).map { it.grams to it.meal }, new.diary.day(today).map { it.grams to it.meal })
    }

    @Test
    fun aClockThatIsAheadDoesNotWinForEver() = runTest {
        val (old, new) = phone() to phone()
        val a = old.eat(450.0)
        link(old, new)
        clock.advance(8.minutes)
        old.diary.changeMeal(a.id, Meal.DINNER)
        old.p2.sync.poll()
        clock.advance((-8).minutes) // the new phone is 8 minutes behind
        new.p2.sync.poll()
        assertEquals(Meal.DINNER, new.diary.day(today).single().meal)
        clock.advance(1.minutes)
        new.diary.changeMeal(new.diary.day(today).single().id, Meal.BREAKFAST)
        new.p2.sync.poll()
        clock.advance(8.minutes)
        old.p2.sync.poll()
        for (p in listOf(old, new)) assertEquals(Meal.BREAKFAST, p.diary.day(today).single().meal)
    }

    @Test
    fun fromTodayLeavesTheEarlierDiaryWhereItIs() = runTest {
        val (old, new) = phone() to phone()
        old.fill()
        new.eat(99.0, yesterday)
        link(old, new, from = today)
        assertEquals(listOf(99.0), new.kcal(yesterday))
        assertFalse(old.kcal(yesterday).contains(99.0))
        assertEquals(old.diary.day(today).size, new.diary.day(today).size)
        assertEquals(1, new.recipes.recipes().size, "recipes come whole")
    }

    @Test
    fun twoPhonesRestoredFromOneBackupDoNotDouble() = runTest {
        val old = phone().also { it.fill() }
        val json = old.backup.exportJson()
        val new = phone().also { it.backup.restore(it.backup.read(json)) }
        link(old, new)
        syncAll(old, new)
        for (p in listOf(old, new)) {
            assertEquals(1, p.diary.day(yesterday).size)
            assertEquals(2, p.diary.day(today).size)
            assertEquals(1, p.recipes.recipes().size)
            assertEquals(1, p.recipes.cookware().size)
            assertEquals(1, p.diary.savedMeals().size)
        }
    }

    @Test
    fun aRestoredPhoneGetsWhatHappenedSinceItsBackup() = runTest {
        val (old, new) = phone() to phone()
        val first = old.eat(450.0)
        link(old, new)
        syncAll(old, new)
        val json = old.backup.exportJson()
        clock.advance(1.days)
        old.diary.delete(first.id)
        new.eat(300.0)
        syncAll(old, new)
        old.backup.restore(old.backup.read(json))
        assertEquals(listOf(450.0), old.kcal())
        syncAll(old, new)
        assertEquals(listOf(300.0), old.kcal(), "the deletion is later than the backup, and the new entry is back")
        assertEquals(listOf(300.0), new.kcal())
    }

    @Test
    fun aThirdPhoneIsLinkedByOneAndKnownToAll() = runTest {
        val (a, b, c) = Triple(phone(), phone(), phone())
        a.eat(100.0)
        link(a, b, "B")
        b.eat(200.0)
        syncAll(a, b)
        link(a, c, "C")
        syncAll(a, b, c)
        assertEquals(setOf("B", "C"), a.p2.devices.devices().map { it.name }.toSet())
        assertEquals(setOf("Phone", "C"), b.p2.devices.devices().map { it.name }.toSet())
        assertEquals(setOf("Phone", "B"), c.p2.devices.devices().map { it.name }.toSet())
        c.eat(300.0)
        b.eat(400.0)
        syncAll(a, b, c)
        for (p in listOf(a, b, c)) assertEquals(listOf(100.0, 200.0, 300.0, 400.0), p.kcal())
    }

    @Test
    fun aRemovedPhoneKeepsItsDiaryAndGetsNothingMore() = runTest {
        val (a, b, c) = Triple(phone(), phone(), phone())
        a.eat(100.0)
        link(a, b, "B")
        link(a, c, "C")
        syncAll(a, b, c)
        val removed = b.id
        a.p2.devices.remove(removed)
        syncAll(b, c)
        assertEquals(listOf("Phone"), c.p2.devices.devices().map { it.name })
        assertTrue(b.p2.devices.devices().isEmpty())
        assertNotNull(b.p2.devices.removedAt())
        assertEquals(listOf(100.0), b.kcal())

        a.eat(200.0)
        b.eat(900.0)
        syncAll(a, b, c)
        assertEquals(listOf(100.0, 200.0), c.kcal())
        assertEquals(listOf(100.0, 900.0), b.kcal())
        // Reading the note ends it: the identity made for the sync is gone, here and on the server.
        b.p2.devices.dismissRemoved()
        b.p2.forgetUnusedIdentity()
        assertNull(b.p2.identity.state())
        assertFalse(removed in relay.devices)
    }

    @Test
    fun aRemovedPhoneIsNotBelievedAnyMore() = runTest {
        val (a, b) = phone() to phone()
        link(a, b)
        // B does not poll, so it does not know; what it still sends is from a stranger.
        a.p2.devices.remove(b.id)
        b.eat(900.0)
        relay.mailbox.removeAll { it.to == b.id }
        b.p2.sync.poll()
        a.p2.sync.poll()
        assertTrue(a.kcal().isEmpty())
    }

    @Test
    fun anOfferIsBelievedOnlyWithTheCodeFromTheScreen() = runTest {
        val victim = phone()
        val attacker = phone()
        attacker.eat(666.0)
        val shown = LinkCode.read(victim.shownCode())!!
        // Knows the keys (the server does), not the token.
        val guessed = LinkCode.create(shown.keys)
        attacker.p2.devices.link(guessed, "x", "y", null)
        victim.p2.sync.poll()
        assertTrue(victim.p2.devices.devices().isEmpty())
        assertTrue(victim.kcal().isEmpty())
    }

    @Test
    fun aCodeIsGoodForFiveMinutesAndForOnePhone() = runTest {
        val (old, new, other) = Triple(phone(), phone(), phone())
        val code = LinkCode.read(new.shownCode())!!
        clock.advance(6.minutes)
        old.p2.devices.link(code, "Tablet", "Phone", null)
        new.p2.sync.poll()
        assertTrue(new.p2.devices.devices().isEmpty())

        val fresh = LinkCode.read(new.shownCode())!!
        old.p2.devices.remove(new.id)
        relay.mailbox.clear()
        old.p2.devices.link(fresh, "Tablet", "Phone", null)
        other.p2.devices.link(fresh, "Tablet", "Other", null)
        new.p2.sync.poll()
        assertEquals(listOf("Phone"), new.p2.devices.devices().map { it.name })
    }

    @Test
    fun aCodeThatWasClosedTakesNoOffer() = runTest {
        val (old, new) = phone() to phone()
        val code = LinkCode.read(new.shownCode())!!
        new.p2.forgetUnusedIdentity()
        assertNull(new.p2.identity.state(), "nothing is left of an identity made for the code")
        assertEquals(P2Devices.Linked.Gone, old.p2.devices.link(code, "Tablet", "Phone", null))
        assertTrue(old.p2.devices.devices().isEmpty())
        assertNull(old.p2.identity.state())
    }

    @Test
    fun withoutAConnectionNothingIsLinked() = runTest {
        val (old, new) = phone() to phone()
        val code = LinkCode.read(new.shownCode())!!
        relay.down = true
        assertEquals(P2Devices.Linked.Failed(RelayProblem.UNREACHABLE), old.p2.devices.link(code, "Tablet", "Phone", null))
        assertTrue(old.p2.devices.devices().isEmpty())
        relay.down = false
        assertEquals(P2Devices.Linked.Done, old.p2.devices.link(code, "Tablet", "Phone", null))
    }

    @Test
    fun aCoachIsNeverADeviceAndCannotSendRows() = runTest {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = false)
        coach.p2.identity.markPhraseConfirmed()
        coach.p2.identity.setCoachMode(true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false)
        coach.p2.sync.poll()

        // A modified coach app sends rows and a device: neither is taken.
        val anna = coach.p2.sync.contacts().single()
        coach.p2.sync.enqueue(anna, MessageType.OWN_ROWS, OwnRowsBody.serializer(), OwnRowsBody("s", 1, 1))
        coach.p2.sync.enqueue(anna, MessageType.ROWS_REQUEST, JsonObject(emptyMap()))
        coach.p2.sync.poll()
        val report = student.p2.sync.poll()
        assertEquals(2, report.dropped)

        // And the coach's code is refused by the scanner of its student.
        assertEquals(P2Devices.Scanned.Contact("Maria"), student.p2.devices.scanned(coach.shownCode()))
        // The invite scanner does not take a device code, the device scanner no invite.
        assertEquals(P2Invites.Read.NotALink, student.p2.invites.read(coach.shownCode()))
        assertEquals(P2Devices.Scanned.NotACode, student.p2.devices.scanned(invite.token.link))
    }

    @Test
    fun aStudentKeepsTheCoachWhenTheSyncStopsAndTheOtherWayRound() = runTest {
        val coach = phone()
        coach.p2.identity.create("Maria", coachMode = true)
        val invite = assertIs<P2Invites.Created.Done>(coach.p2.invites.create()).invite
        val student = phone()
        val tablet = phone()
        val read = assertIs<P2Invites.Read.Ok>(student.p2.invites.read(invite.token.link))
        student.p2.invites.accept(read, "Anna", AccessLevel.TOTALS, recipes = false)
        link(student, tablet)
        assertTrue(tablet.p2.sync.contacts().isEmpty(), "the coach stays with the phone that has it")

        student.p2.leaveCoach()
        assertEquals(1, student.p2.devices.devices().size)
        student.p2.stopDeviceSync()
        assertNull(student.p2.identity.state())
        tablet.p2.sync.poll()
        assertTrue(tablet.p2.devices.devices().isEmpty())
    }

    @Test
    fun afterALongSilenceEverythingIsAskedForAgain() = runTest {
        val (old, new) = phone() to phone()
        link(old, new)
        syncAll(old, new)
        val date = today
        old.eat(300.0)
        old.p2.sync.poll()
        relay.mailbox.clear() // what the relay deletes after 30 days
        clock.advance(31.days)
        new.p2.sync.poll()
        old.p2.sync.poll()
        new.p2.sync.poll()
        assertEquals(listOf(300.0), new.kcal(date))
    }

    @Test
    fun aLongDiaryGoesInSeveralMessages() = runTest {
        val (old, new) = phone() to phone()
        repeat(1500) { old.eat(100.0 + it, today.minus(DatePeriod(days = it % 300))) }
        link(old, new)
        syncAll(old, new)
        val from = today.minus(DatePeriod(days = 299))
        assertEquals(old.diary.dayTotals(from, today), new.diary.dayTotals(from, today))
        assertEquals(1500, (0 until 300).sumOf { new.diary.day(today.minus(DatePeriod(days = it))).size })
    }
}
