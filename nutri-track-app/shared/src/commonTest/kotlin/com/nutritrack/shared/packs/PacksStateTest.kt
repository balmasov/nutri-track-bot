package com.nutritrack.shared.packs

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** When the screens say that the food database is being updated. */
class PacksStateTest {
    private fun with(activity: PackActivity) = PacksState.EMPTY.copy(
        packs = PacksState.EMPTY.packs.map { if (it.kind == PackKind.BRANDED) it.copy(activity = activity) else it },
    )

    @Test
    fun theFoodsAreChangingWhileAPackIsWrittenIntoTheDatabaseOrRemovedFromIt() {
        assertTrue(with(PackActivity.Installing(0, 0)).changingFoods) // from the first moment, before a row is counted
        assertTrue(with(PackActivity.Installing(10, 100)).changingFoods)
        assertTrue(with(PackActivity.Removing).changingFoods)
    }

    @Test
    fun aDownloadAWaitOrAFailureDoesNotTouchTheDatabase() {
        val others = listOf(
            PackActivity.Idle, PackActivity.Waiting(forWifi = true), PackActivity.Waiting(forWifi = false),
            PackActivity.Downloading(1, 2), PackActivity.Verifying, PackActivity.Failed(PackFailure.UNREACHABLE),
        )
        for (activity in others) assertFalse(with(activity).changingFoods, "$activity")
        assertFalse(PacksState.EMPTY.changingFoods)
    }
}
