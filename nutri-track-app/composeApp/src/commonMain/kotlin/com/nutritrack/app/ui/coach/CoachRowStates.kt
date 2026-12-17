package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable
import com.nutritrack.app.core.P2Status
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.more_coach_off
import com.nutritrack.app.resources.more_coach_on
import com.nutritrack.app.resources.more_coach_setup
import com.nutritrack.app.resources.privacy_coach_off
import com.nutritrack.app.resources.privacy_coach_on
import com.nutritrack.app.resources.privacy_coach_student
import com.nutritrack.app.ui.text.stringResource

/** The More row's state line of Coach and sharing. */
@Composable
fun coachRowState(p2: P2Status): String = stringResource(
    when {
        p2.coachActive -> Res.string.more_coach_on
        p2.setupPending -> Res.string.more_coach_setup
        else -> Res.string.more_coach_off
    },
)

/** Privacy's line for coach features: off, or what passes through the server (UX 3.12). */
@Composable
fun privacyCoachState(p2: P2Status): String = stringResource(
    when {
        p2.coachActive -> Res.string.privacy_coach_on
        p2.coach != null -> Res.string.privacy_coach_student
        else -> Res.string.privacy_coach_off
    },
)
