package com.nutritrack.app.ui.navigation

import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.ic_diary
import com.nutritrack.app.resources.ic_more
import com.nutritrack.app.resources.ic_recipes
import com.nutritrack.app.resources.ic_report
import com.nutritrack.app.resources.ic_students
import com.nutritrack.app.resources.nav_diary
import com.nutritrack.app.resources.nav_more
import com.nutritrack.app.resources.nav_recipes
import com.nutritrack.app.resources.nav_report
import com.nutritrack.app.resources.nav_students
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/*
 * Each top-level destination is a nested navigation graph, so its inner screens keep the tab selected and each
 * tab keeps its own back stack. The graph route is defined here; the screens' routes live in the feature package.
 */
@Serializable data object DiaryGraph
@Serializable data object RecipesGraph
@Serializable data object ReportGraph
@Serializable data object StudentsGraph
@Serializable data object MoreGraph

/**
 * The destinations of the navigation bar (phones) or rail (tablets, landscape), in display order.
 * "Students" shows only with coach mode on, between Report and More: four destinations by default, five with
 * coach mode (UX foundation 2.2). Use [visibleDestinations], not `entries`, to build the bar.
 */
enum class TopLevelDestination(
    val graph: Any,
    val label: StringResource,
    val icon: DrawableResource,
    val coachOnly: Boolean = false,
) {
    DIARY(DiaryGraph, Res.string.nav_diary, Res.drawable.ic_diary),
    RECIPES(RecipesGraph, Res.string.nav_recipes, Res.drawable.ic_recipes),
    REPORT(ReportGraph, Res.string.nav_report, Res.drawable.ic_report),
    STUDENTS(StudentsGraph, Res.string.nav_students, Res.drawable.ic_students, coachOnly = true),
    MORE(MoreGraph, Res.string.nav_more, Res.drawable.ic_more),
}

/** The destinations shown in the bar or rail, in order. */
fun visibleDestinations(coachMode: Boolean): List<TopLevelDestination> =
    TopLevelDestination.entries.filter { coachMode || !it.coachOnly }
