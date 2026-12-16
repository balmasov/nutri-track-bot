# S3-01 notes: dry/cooked logging, volume servings, OFF ingredients, lite mode

## Summary

_Updated after each part. Latest update: part 1 (log by dry or cooked weight) done._

### PRs (stacked, into `mobile-app`, none merged)

| Part | PR | Branch | Base | CI |
|---|---|---|---|---|
| 1. Log by dry or cooked weight | (opening) | `feature/app-dry-cooked-logging` | `mobile-app` | local green |

### Hand tests for the phone (not connected during this run)

1. **Dry rice:** Add food → "rice 70g dry" → raw rice. The sheet shows "I weighed it: raw | cooked" on raw,
   "70 g raw ≈ 189 g cooked" (the number follows the factor in use) and the factor line with Change. Log. The diary
   row says "70 g raw".
2. **Cooked rice:** "rice 200g cooked" → cooked rice. The sheet opens on cooked: "200 g cooked ≈ … g raw"; the
   calories are those of the raw grams (about 270 kcal at ×2.7, not 260 kcal of 200 g cooked rice).
3. **Change:** on the factor line → My yields for rice → Enter both weights 100 / 700 is refused ("That makes ×7,
   outside 0.2 to 5"); 100 / 250 is saved; Back → the sheet is still open, with the typed number, and the new
   factor.
4. **No factor:** a food with a pair but no reference factor (none in the shipped data; on the emulator one pair's
   factor was set to NULL by hand) → "We don't have a cooking factor for this food yet." → cooked can't be logged
   ("To log it by its cooked weight, …") → Enter both weights 70 / 182 → the conversion line appears → Log. My
   yields lists the food.
5. **Recent and repeat:** Recent shows "200 g cooked"; tapping it opens the sheet on cooked 200 g; "+" logs 200 g
   cooked again with today's factor.
6. **Edit:** tap the cooked rice entry → switch to raw → "200 g raw ≈ 520 g cooked", Save → the entry is raw rice
   200 g; Undo brings back the cooked entry.
7. RU and EN at 200 % font for 1–6; TalkBack reads "I weighed it", the chips, and "Change the cooking factor of …".

### Open questions (most important first)

1. **Foods without a pair can't start a factor from the sheet.** UX 3.3 shows the switch "only when the food has a
   raw/cooked pair" (or, per the prompt, a factor of the user's own). A raw food without a pair (salmon) therefore
   shows no switch until the user cooks it once as a one-ingredient recipe. Showing the switch on every raw food
   would put "raw | cooked" on bananas. Decided: keep the rule; confirm, or allow a switch for raw/dry foods of
   chosen kinds (that needs a food-group signal in the data, which the app does not have).
2. **Which food a cooked log stores.** Decided: the food of the state the user weighed (cooked rice when weighed
   cooked, raw rice when weighed raw), with the grams as typed, the other state's grams, the factor and its source,
   and the raw food's values for the raw grams. The bot stores the cooked food with converted grams when the user
   types raw; the app keeps what was typed, because the entry sheet edits that number. Confirm or change.
3. **Edit uses today's factor.** Decided: changing the amount or the state of a weighed entry converts it with the
   factor in use at the time of the edit (the user is correcting the entry with what the app knows now); if the
   user deleted their factors since, the factor the entry was logged with is kept. Undo restores the entry exactly.
   Plain +/− steps scale the snapshot and the other state's grams together (no new factor). Confirm or change.
4. **Saved meals of a weighed entry** keep the raw food and the raw grams (what the values are), so the meal logs
   the same calories but appears as the raw food. Decided because a saved-meal item has no state column; confirm,
   or ask for the state to be kept in saved meals too.
5. **"Measured when cooked" for Enter both weights.** A pair of weights saves a measured factor (no recipe), and My
   yields counts it among "cooks counted". Decided: same priority as a cooked recipe (the user measured it); the
   wording is unchanged. Confirm or ask for a separate wording.
6. **The state word stays in the search text** ("rice cooked"), because "сухое молоко" (powdered milk) and "сыр"
   (cheese) contain state words; the state only matters for a food with a pair. Decided; confirm.
7. **CSV:** four columns at the end (`weighed_as`, `other_state_grams`, `yield_factor`, `yield_source`). The bot's
   table doesn't have them; columns were appended so that a reader of the old layout still works. Confirm.

### Found and not reproduced

- Once, right after a cold start, the Add food screen opened blank (bottom bar only) after a tap that landed while
  the database was migrating; Back left the app. It did not happen again in about 20 tries. Listed in case the
  phone shows it.

## Part 1: log a single food by dry or cooked weight

**What changed**
- Amount sheet (`ui/addfood/AmountSheet.kt`, `WeighedPart.kt`): "I weighed it: dry/raw | cooked" for a food with a
  raw/cooked pair or a factor of the user's; the word comes from the food's own state (`PrepState.DRY` → "dry",
  everything else "raw", as the bot does). It opens on: a Recent/repeat entry's state, a state typed in the search,
  the state last used for this food (`WeighPreferences`, remembered on Log), else the opened food's own state.
  Switching changes the state, never the typed number. Conversion line "70 g dry ≈ 189 g cooked" (live), factor
  line "×2.7 · your measurement, Nov 12" / "your factor" / "USDA reference" with Change. No factor: "We don't have a
  cooking factor for this food yet." with Enter both weights and Type a factor; out-of-range factors and pairs are
  refused with the range from `YieldMath.MIN_YIELD/MAX_YIELD`.
- Change opens **My yields for this food** (new route `MyYieldOf`, `ui/recipes/MyYieldScreen.kt`): the factor in
  use, measured count, a typed factor that measured ones outrank, Enter both weights, Type a factor, Forget, with
  Undo. The Add food sheet survives the trip (its request is saveable now).
- Domain (`shared`): `DiaryService.weighed`, `logWeighed`, `changeWeighed`, `weighedEntry`; repeat re-converts with
  today's factor; copies keep the snapshot; `MyYieldsService.addMeasured` (a measured factor without a recipe);
  `YieldRepository.saveMeasured` takes a null recipe.
- Storage: migration `5.sqm` (schema 5 → 6) adds `diary_entry.weighed_as`, `other_grams`, `yield_factor`,
  `yield_source`; schema snapshot `5.db`. Backup: four optional fields in the entry rows (no format bump; old files
  restore as ordinary entries, older apps ignore the fields). CSV: four columns at the end.
- Search: "rice 200g cooked", "рис 70 г сухого", "70 g dry rice → cooked" open the sheet on that amount and state
  (`TypedShortcut` + `YieldTextParser`); only a typed weight unit makes an amount.
- Diary row, Recent and the entry sheet show "200 g cooked"; the entry sheet changes the state and the grams.

**Tests:** `DiaryWeighedTest` (pair with factor, cooked side, dry vs raw, own factor without pair, measured >
typed > reference, implausible pairs, oz, repeat with today's factor and without a factor, edit + Undo, steps,
copies, saved meals), `DiaryWeighedMigrationTest` (5 → 6 on the real snapshot, schema equals a new install),
`BackupServiceTest` (a weighed entry round-trips), `DiaryCsvExportTest`, `WeighInfoTest`, `TypedShortcutTest`.

**Emulator (Pixel 7 API 35, 2026-12-15):** hand tests 1–7 above, done; screenshots `stage3/74`–`83`.
Local CI: 564 tests, 0 skipped, 0 failed.
