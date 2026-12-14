package com.nutritrack.app.ui.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.core.rememberDataVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.datetime.LocalDate

/**
 * Which day the Diary shows, kept as an `Int` for saved state: [FOLLOW_TODAY], or the epoch day of a date the user
 * picked. Following today means the day moves on by itself after midnight; a picked date stays.
 */
internal object DiaryDay {
    const val FOLLOW_TODAY = -1

    /** The day to show; null while today is not known yet. */
    fun shown(selection: Int, today: LocalDate?): LocalDate? =
        if (selection == FOLLOW_TODAY) today else epochDayToDate(selection.toLong())

    /** The user moved to [date]: picking today means following it from now on. */
    fun select(date: LocalDate, today: LocalDate?): Int = if (date == today) FOLLOW_TODAY else date.epochDay()

    /**
     * Today changed from [oldToday] to [newToday] (midnight, a time zone change). A user who was looking at the old
     * today moves to the new one; another date stays where it is.
     */
    fun afterTodayChanged(selection: Int, oldToday: LocalDate?, newToday: LocalDate?): Int =
        if (selection != FOLLOW_TODAY && oldToday != null && shown(selection, oldToday) == oldToday && newToday != oldToday) {
            FOLLOW_TODAY
        } else {
            selection
        }
}

/**
 * The user's today, kept current: again at local midnight while the screen is shown, whenever the app comes back to
 * the foreground (the phone may have slept past midnight, or the time zone changed), and after a change of user data
 * (the zone setting). Null until it is first known.
 */
@Composable
internal fun rememberToday(): State<LocalDate?> {
    val app = LocalAppCore.current
    val version by rememberDataVersion()
    val owner = LocalLifecycleOwner.current
    var starts by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) starts++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return produceState<LocalDate?>(null, starts, version) {
        app.core.diary.todays().flowOn(Dispatchers.Default).collect { value = it }
    }
}
