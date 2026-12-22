package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable
import com.nutritrack.app.core.P2Status
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.level_full
import com.nutritrack.app.resources.level_plans_only
import com.nutritrack.app.resources.level_totals
import com.nutritrack.app.resources.more_coach_broken
import com.nutritrack.app.resources.more_coach_gone
import com.nutritrack.app.resources.more_coach_keys
import com.nutritrack.app.resources.more_coach_moved
import com.nutritrack.app.resources.more_coach_off
import com.nutritrack.app.resources.more_coach_on
import com.nutritrack.app.resources.more_coach_setup
import com.nutritrack.app.resources.more_coach_student
import com.nutritrack.app.resources.privacy_coach_off
import com.nutritrack.app.resources.privacy_coach_on
import com.nutritrack.app.resources.privacy_coach_paused
import com.nutritrack.app.resources.privacy_coach_student
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.envelope.AccessLevel
import org.jetbrains.compose.resources.StringResource

/** The More row's state line of Coach and sharing. */
@Composable
fun coachRowState(p2: P2Status): String {
    val coach = p2.coach
    return when {
        p2.identity?.keysMissing == true -> stringResource(Res.string.more_coach_keys)
        p2.movedAt != null -> stringResource(Res.string.more_coach_moved)
        p2.coachActive -> stringResource(Res.string.more_coach_on)
        coach != null && coach.state == ContactState.BROKEN -> stringResource(Res.string.more_coach_broken)
        coach != null && !coach.reachable -> stringResource(Res.string.more_coach_gone)
        coach != null -> stringResource(
            Res.string.more_coach_student,
            coach.name,
            if (coach.state == ContactState.STOPPED) stringResource(Res.string.level_plans_only) else levelShort(coach.level),
        )
        p2.setupPending -> stringResource(Res.string.more_coach_setup)
        else -> stringResource(Res.string.more_coach_off)
    }
}

/** The level in one or two words (the More row). */
@Composable
fun levelShort(level: AccessLevel): String = stringResource(
    when (level) {
        AccessLevel.PLANS_ONLY -> Res.string.level_plans_only
        AccessLevel.TOTALS -> Res.string.level_totals
        AccessLevel.FULL -> Res.string.level_full
    },
)

/** Privacy's line for coach features: off, paused, or what passes through the server (UX 3.12). */
@Composable
fun privacyCoachState(p2: P2Status): String = stringResource(privacyCoachLine(p2.coachActive, p2.coach != null, p2.offlineOnly))

/** In offline-only mode nothing passes, whatever is turned on: the page says "nothing leaves this phone" above it. */
internal fun privacyCoachLine(coaches: Boolean, hasCoach: Boolean, offlineOnly: Boolean): StringResource = when {
    !coaches && !hasCoach -> Res.string.privacy_coach_off
    offlineOnly -> Res.string.privacy_coach_paused
    coaches -> Res.string.privacy_coach_on
    else -> Res.string.privacy_coach_student
}
