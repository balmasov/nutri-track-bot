package com.nutritrack.app.ui.diary

import com.nutritrack.shared.diary.model.DiaryEntry

/**
 * What is being selected on a day (multi-select, UX foundation 3.1). Selecting is a mode of its own: it starts with a
 * long press on an entry, which selects it, or with "Select" in the day's menu, with nothing selected yet. It ends
 * with Back, ✕ or one of its actions, and not by itself when the last entry is taken out again: what the top bar
 * and a tap on a row do then never changes under the finger.
 *
 * @property on  entries are being selected: rows show check boxes and a tap selects
 * @property ids the selected entries; empty while [on] is false
 */
internal data class DaySelection(val on: Boolean, val ids: Set<Long>) {
    /** Selects the entry, or takes it out again. Turns selecting on. */
    fun toggled(id: Long): DaySelection = DaySelection(true, if (id in ids) ids - id else ids + id)

    /** The selected ones that are among [entries]: an entry that left the day meanwhile counts no more. */
    fun of(entries: List<DiaryEntry>): Set<Long> = entries.mapNotNullTo(LinkedHashSet()) { e -> e.id.takeIf { it in ids } }

    companion object {
        val OFF = DaySelection(false, emptySet())

        /** "Select" in the day's menu: selecting, and nothing selected yet. */
        val STARTED = DaySelection(true, emptySet())
    }
}
