# S5-03 notes: templates, copying and shared editing

Prompt: `docs/prompts/app-stage5/S5-03-templates-copy-and-shared-editing.md` (branch `docs/app-stage2-prompts`).
Run unattended in the night of 23 to 24 December 2026, right after S5-02, as one stack of pull requests.

## Morning summary (S5-02 and S5-03 together)

*This summary is filled in at the end of the run. Until then the state is in the sections below.*

## Part 1: fast day editing

Branch `feat/app-fast-day-editing`, on top of S5-02's last branch `feat/app-direct-off-lookup` (PR #81).

What was built: swipe a row to the left to delete it, with Undo; one edit sheet (amount in every unit the food has,
"I weighed it", Change food, calories and macros by hand with a marker and Reset, meal, Repeat, Delete, one Save);
"Clear this meal" with one Undo; `diary_entry.uid`, `author`, `edited` (schema 18) with a migration, its test, the
backup and the device sync.

### Decisions to confirm

1. **Decided: a swipe to the left on an entry's row deletes it; a swipe to the right on a row still changes the
   day**, because the day swipe is used all the time and taking both directions away from rows would leave a full
   day with little room to swipe. To go to the *next* day from a full list: swipe on a meal title, the summary or the
   empty space, or tap "›". Confirm or change (the other choice: rows take both directions, the day changes only by
   the arrows and the week strip).
2. **Decided: the row goes at 40 % of its width, or at 15 % when flicked (faster than 800 dp/s)**, because a slow
   short pull is how a slip looks, and Undo covers the rest. Confirm or change the numbers after using it on the phone.
3. **Decided: no confirmation before the swipe deletes, only Undo** (your words: "one swipe, with Undo"). The
   snackbar stays 10 seconds, longer with Android's accessibility timeout. After that the entry is gone from the day
   (it is kept as a deleted row, as before, but nothing in the app brings it back). Confirm or change.
4. **Decided: "Change food" keeps the grams, not the servings**, because "150 g of rice" should become "150 g of
   buckwheat" and a serving of another food is another weight. A quick add, which has no amount, opens on what the
   amount sheet would open on (a label serving, the last amount, else 100 g). Confirm or change.
5. **Decided: the chooser for "Change food" has the search, Recent, Frequent and Recipes, but no scanner, no quick
   add and no saved meals**, because a saved meal is several entries and the other two start flows that end in
   logging something new. To turn an entry into a product that is not on the phone yet, scan it first. Confirm or
   change (the scanner could be added later).
6. **Decided: calories and macros typed by hand scale with the amount** (300 kcal typed for 50 g become 600 kcal at
   100 g), because the typed numbers describe the food better than the database did, and the amount is a separate
   fact. Another food or another weighed state drops them: they were about the old food. Confirm or change.
7. **Decided: "edited" is shown only when a food's values were replaced**, so a quick add (which is nothing but typed
   numbers) never carries the marker, and "Reset to the food's values" is offered only for entries that have a food.
   Confirm or change.
8. **Decided: Repeat, "again" and copying keep hand-typed values and the marker**, because the copy should be what
   the user sees in the row they copy. Confirm or change.
9. **Decided: a reset on a food that is no longer on the phone is refused in the sheet** ("This food’s values are no
   longer on the phone.") and the entry keeps its typed values. Confirm or change.
10. **Decided: `diary_entry.uid` is a random UUID with a plain index, not a UNIQUE one**, because device sync writes
    rows with "insert or replace" and a restore of a backup made on another phone can bring a row whose uid a local
    row already has for a moment; a UNIQUE index would silently delete the other row. Lookups take the live row
    first. Confirm or change.
11. **Decided: the migration gives every old entry a random UUID on each phone by itself.** With linked phones this
    means that after the update each phone sees all its old entries as changed once and sends them again; the later
    stamp wins and both phones end with the same uid (tested: `EntryNamesSyncTest`). The cost is one large sync after
    the update. The other way, deriving the uid from the sync name, cannot be written as a SQL migration. Confirm or
    change.
12. **Decided: the backup format stays 3**, because the three fields are optional additions that an older app
    ignores, and a backup from before simply gets new UUIDs when restored. Part 2 adds tables to the backup; the
    format number is looked at again there.
13. **Decided: `author` is cleared only when the content of an entry changes**, not when only its meal changes,
    so "Added by Maria" (part 4) survives the student moving the dish to another meal. Confirm or change.
14. **Decided: the hand-typed fields use the app's number format** ("4,3" in Russian), found on the emulator: they
    first showed "4.3". The quick-add sheet still writes a dot in its fields in Russian (it did before this prompt);
    not changed here. Confirm, or say that quick add should follow.
15. **Decided: a text was added for the chooser when neither our server nor Open Food Facts answers** ("Try again,
    or choose a food that is already on this phone"), because the two existing texts tell the user to scan or to log
    only the calories, and the chooser offers neither.

### Found and fixed while checking on the emulator

- Calories typed after "Edit calories and macros" did not reach the totals line or Save: the sheet had computed its
  edit before the fields were filled and was not told when they changed. Fixed, with a test
  (`EntryDraftTest.whatTheSheetReadBeforeTheFieldsWereFilledFollowsWhatIsTypedLater`).
- At 200 % font the wrapped Save button touched the buttons above it. Fixed (8 dp between the lines).

### Checks

- Shared tests: `DiaryEditTest` (20), `DayEditingMigrationTest` (3, on the schema 17 snapshot), `OldBackupRestoreTest`
  (+2), `EntryNamesSyncTest` (3). App tests: `EntryDraftTest` (12), `SwipeToDeleteTest` (6, Robolectric).
- Emulator (Pixel 7, API 35), the install of PR #81 updated in place (schema 17 → 18, three entries got UUIDs):
  swipe left and Undo; a short slow pull comes back; a swipe to the right on a row goes to yesterday; a swipe on a
  meal title changes the day. Edit sheet: 1 serving → g → 50 g with the totals following, Save, Undo; typed 300 kcal,
  "Typed by hand", the "edited" marker in the day, Reset, Save, Undo; Kinder bueno → "Rice, cooked, NFS" keeping 50 g
  and dinner, Save, Undo (uid and time unchanged); raw salmon → cooked (the cooked food and 127.1 g raw, as the
  amount sheet logs it), Undo; the quick add's sheet; Clear this meal and Undo. Russian at 100 % and 200 %, English
  at 200 %.
- TalkBack: the row's actions "Edit", "Repeat", "Delete", "Select" are in the accessibility tree
  (`SwipeToDeleteTest.theRowKeepsItsDeleteActionForTalkBack` for the wrapper; they were there before). Not listened
  to with TalkBack itself.
- **Phone: not checked.** `adb devices` showed only the emulator all night; the phone was not visible over USB.
