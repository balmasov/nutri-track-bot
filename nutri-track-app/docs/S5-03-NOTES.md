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
- Full local app CI on this branch: 1082 tests, 0 failed, 0 skipped (713 shared, 369 app). Server `mvn clean verify`
  with this branch's schema files (`-Dnutritrack.app.sqldelight.dir=…`), run on the server branch of PR #82: 433 unit
  and 138 integration tests, 0 failed, 0 skipped. Why not inside this branch: see "The server build inside the app
  stack" in `S5-02-NOTES.md`.
- Pull request: #83 (`feat/app-fast-day-editing` → `feat/app-direct-off-lookup`).

## Part 2: day templates

Branch `feat/app-day-templates`, on top of part 1 (PR #83).

What was built: "Save day as template" in the day menu; Recipes → Templates (apply, edit, name and description,
delete with Undo); "Edit template", a day-like editor with part 1's swipe, sheet and Clear this meal; "Apply to
days…" for one day, several days in a calendar, weekdays for N weeks or until a date, with Add to them / Replace
them, the one-line preview, the 366-day limit, one Undo for the whole batch and a history with "Remove these
entries"; schema 19 (`day_template`, `day_template_item`, `template_apply`, `diary_entry.batch_uid`) with a
migration and its test, backup format 4 and the device sync kind `template`.

### Decisions to confirm

1. **Decided: applying a template writes ordinary diary entries, exactly as if you had logged them**, because that
   is your decision for S5-03 ("no Ate buttons"). So a future day that got a template is in that day's totals and in
   its week's report like any logged day, whether or not the food was eaten in the end. Confirm or change (the other
   choice would be a "planned" state, which you ruled out).
2. **Decided: "for N weeks" counts weeks from the start date, not calendar weeks.** From Wednesday Dec 23 for 4
   weeks covers Dec 23 to Jan 19, so "every Monday" gives Dec 28, Jan 4, 11, 18: always N of each chosen weekday.
   Confirm or change.
3. **Decided: "By weekday" opens with the start day's weekday chosen and 4 weeks**, because an empty form needs
   more taps than a preset that is often right. Confirm or change.
4. **Decided: more than 366 days is refused outright, never shortened**, in the screen (a sentence, the button off)
   and again in the service. "Until a date" two years ahead with one weekday (104 days) is fine: the limit is on days
   written, not on the span. Confirm or change the number.
5. **Decided: the snackbar's Undo takes back everything the application did (its entries go, replaced entries come
   back, the history line goes); "Remove these entries" in the history only removes that application's entries that
   are still there.** Entries that "Replace them" took out do not come back that way. An entry of the batch that
   you deleted yourself stays deleted; one you edited is still that batch's entry and goes with the rest (and comes
   back, edited, with that button's Undo). Confirm or change.
6. **Decided: a template is a snapshot, in both directions.** Editing the day afterwards does not change the
   template; editing the template does not change days it was applied to. Its items keep hand-typed values, the
   "edited" marker and the weighed state. They drop what belongs to the day only: the saved meal an entry came
   from, and who wrote it.
7. **Decided: an applied entry keeps the template's values even if the food was changed since** (the diary's
   snapshot rule). A food that only a template uses is kept when its database is removed, as for diary entries.
8. **Decided: the suggested name is the day's date ("Wed, Dec 23"), selected so that typing replaces it**, because
   an empty required field is one more step. Names need not be unique. Name up to 60 characters, description up to
   200. Confirm or change.
9. **Decided: "+" on a template in the list opens "Apply to days…", it does not apply to today at once**, because
   writing a whole day by one accidental tap is expensive even with Undo. Confirm or change (a one-tap "Apply to
   today" could be added to the menu).
10. **Decided: adding to a template uses the edit sheet, not the amount sheet**: "+ Add to lunch" opens the food
    search, the chosen food opens the same sheet as a tap on a row, with "Add" in place of "Save". "Quick add" in the
    meal menu opens it on the four numbers. Saved meals and the scanner are not offered there (as for "Change food").
    Confirm or change.
11. **Decided: templates are in the backup, and the backup format is now 4**, because an older app would restore a
    newer file and drop the templates without a word; now it says the file is from a newer version. Files of formats
    1 to 3 restore as before.
12. **Decided: templates and their history go to your linked phones**, as saved meals do, as one row per template;
    the later change of a template wins as a whole. Confirm or change.
13. **Decided: Russian says «Применён 23 дек.: 26 дней»** for "Applied to 26 days on Dec 23", because a counted
    phrase in this app starts with its number (the plural rule picks the word form), and «к 26 дням» needs a case
    the plural strings do not have. Confirm or reword.
14. **Decided: the week in the calendar starts as the Diary's week strip does** (from the phone's region, not the app
    language), so an English-region phone shows Sunday first in Russian too. That was the rule before; it only shows
    more in a month grid.
15. **Not done in this part: a template made from scratch** (without saving a day first). The prompt asks only for
    "Save day as template"; an empty template can be emptied and refilled in the editor. Say if a "New template"
    button is wanted.

### Found and fixed while checking on the emulator

- Russian at 200 % font: the label "Короткое описание (необязательно)" of the description field wrapped to three
  lines and ran into the name field above. Now the label is "Описание" with "Необязательно" under the field, and the
  dialog scrolls.
- Russian: the history said «удалены 23 дек..» (the short month has its own full stop). Reworded to
  «Удалены из дневника: 23 дек.», and the English to match.
- A history line into another year said "Dec 23 – January 13, 2027"; now both ends say their year.
- "Choose at least one day." was shown for an empty number of weeks and for an end date before the start. Each has
  its own sentence now.

### Checks

- Shared tests: `TemplateScheduleTest` (9), `TemplateServiceTest` (19: every schedule, add and replace, the limit,
  Undo, the history and "Remove these entries", three time zones a day apart, the weeks of both daylight saving
  changes in New York),
  `TemplateBackupTest` (5), `TemplateMigrationTest` (3, on the schema 18 snapshot), `TemplatesSyncTest` (3). App
  tests: `DaysChoiceTest` (9), `DaysPickerTest` (6, Robolectric), `TemplateScreensTest` (8, Robolectric).
- Emulator (Pixel 7, API 35), the install of part 1 updated in place (schema 18 → 19, the four entries kept): save
  today as "Training day" with a description; the list; the editor: swipe and Undo, 50 g → 80 g with Undo, a food
  added to breakfast, a calories-only item, Clear this meal and Undo; apply to Dec 24, 26 and 30 from the calendar
  (18 entries, one batch id per application); the history line, "Remove these entries" and Undo; Mondays and
  Wednesdays for 4 weeks with "Replace them" (8 days, today's own four entries replaced) and Undo (all back, the
  history line gone); 60 weeks of every day refused; "Until a date" with its date dialog; rename; delete and Undo.
  English at 100 % and 200 %, Russian at 200 %.
- TalkBack: read from the accessibility tree, not listened to. A calendar day is a check box with its whole date
  ("Thursday, December 24", checked or not); a weekday chip says the whole word; the rows of the editor have "Edit"
  and "Delete" actions; the list row has "Apply “Training day”", "Name and description" and "Delete"; the preview
  line is a live region.
- **Phone: not checked** (not visible over USB).
- Full local app CI on this branch: 1144 tests, 0 failed, 0 skipped (752 shared, 392 app). Server
  `mvn clean verify` with this branch's schema files, run on the server branch of PR #82: 433 unit and 138
  integration tests, 0 failed, 0 skipped (`PackSchemaTest` 3 of 3: the pack tables did not change).

## Part 3: copying between coach and student

Branch `feat/app-coach-diary-copy`, on top of part 2 (PR #84).

What was built: two people can be coach and student of each other (one pair of phones, two connections); a coach
shares its own diary per student (off by default, Daily totals or Full diary) from the student's Access tab; the
student sees it under Coach and sharing → Coach's diary, read-only, with date navigation; "Copy to my diary" on an
entry, a meal, the day and the week of any day shared with the full diary, on both sides, with the days screen of
the templates (any days or whole weeks, add or replace, preview, one Undo); schema 20 with a migration and its
test; backup format 5.

### Decisions to confirm

1. **Decided: copying to several students at once moves to part 4's PR**, because it writes into another person's
   diary: it needs `diary_edit` and the "Can edit my diary" permission, which are part 4. Part 3 has every copy
   into one's **own** diary. Confirm or change.
2. **Decided: a contact is a connection, the phone plus the role it has here** (`p2_contact` keyed by device id and
   role), because you asked for both relations side by side. A mutual pair is two rows per phone with their own
   level, state, plans and waiting messages; ending one leaves the other. The migration rebuilds the P2 tables
   (foreign keys stay on) and keeps every row. Confirm or change.
3. **Decided: a message says which connection it is about.** Types that only one side sends say it by themselves
   (a plan comes from a coach). `day_sync`, `access_change` and `resync_request` now go both ways and carry an
   optional body field `role`; without it they mean what they did before. Nothing changed for the server. A message
   for a connection the phone does not have is dropped (stricter than before: a known phone could send any type).
   Confirm or change.
4. **Decided: the coach's sharing is per student and off by default, with the same three levels**, because the
   prompt says "same levels, off by default". "Nothing" is the old `plans_only`. It is independent of what the
   student shares: a student who stopped sharing but stays connected still gets the coach's days. Confirm or change.
5. **Decided: a new accept ("Invite again") and a student who left start at "Nothing" again**, because a new
   connection should not inherit a consent given to the old one. Confirm or change.
6. **Decided: the coach's diary covers the last 30 days up to today, like a student's**, because the prompt says
   "same message, same limits". Days written ahead (a template applied to next week) are **not** shown to the
   student until they come. If you want students to copy the coach's coming week, the limit has to grow forwards:
   say so. Confirm or change.
7. **Decided: the student's phone keeps at most the level the coach last told it, and drops days sent before the
   last change**, so a lowered level cannot be undone by a late or a hostile message. Confirm or change.
8. **Decided: a student on an older app gets nothing of the coach's diary until it updates**, and after the update
   only when the coach's days next change or the coach switches the sharing off and on. The older app ignores the
   new messages silently (its handlers accept `day_sync` only from a student). The coach's screen does not say
   that the student's app is too old, because the coach's phone cannot know. Confirm or change (a version field in
   the accept message would let the coach's phone say it; that is a protocol change).
9. **Decided: a copy is the copier's own entry and tells the other phone nothing.** Name, grams and values as
   shared, no food reference (the food may not exist on the copier's phone), no author mark. So a copied entry
   cannot be "changed food" into a database food without choosing one, and its values do not follow later
   corrections on the other side: that is your "copies are snapshots". Confirm or change.
10. **Decided: copying needs the foods, so "Daily totals" offers no copy**, with a sentence that says why ("…shares
    daily totals only, so there are no foods to copy"). Confirm or change (the other choice: copy the day's totals
    as one calories-only entry).
11. **Decided: a week is the week as the copier's calendar shows it** (Sunday or Monday first, by the phone's
    region), and it goes onto whole weeks: each day lands on the same weekday. A day the copied week has nothing
    for leaves its target day alone, also with "Replace them", so copying a week with three logged days does not
    empty the other four. Confirm or change.
12. **Decided: the invite of one's own student is accepted with a notice, not a second confirmation.** The accept
    screen says "Anna is your student and stays your student. After this, Anna is also your coach…" above the usual
    consent. Confirm or change.
13. **Decided: backup format 5.** A backup can now hold two rows for one phone and the coach's sharing level; an
    older app refuses it instead of losing one of the rows. Backups of formats 1 to 4 restore as before. The
    coach's days on a student's phone are not in the backup (as students' days are not on a coach's); a restore
    asks for them again. Confirm or change.
14. **Decided: the screens do not ask the relay when they open.** The coach's diary and a student's day show what
    the last poll brought (when the app opens or is left, every 15 minutes), with "Last update received …", as the
    student's Day tab did before. Sharing changes are sent at once. Confirm or change (a pull-to-refresh or a poll
    on opening these screens is small).

### Found and fixed while checking on the emulators

- Russian at 200 % font: "Что Maria видит из вашего дневника" with "Изменить" at the end of the row wrapped into
  a narrow column, and so did "Дневник тренера" with "Открыть". Both buttons are under their rows now.
- Three new text keys clashed with existing ones (`copy_title`, `copy_confirm`, `snackbar_copied`); the build
  takes the last one silently, so the old "Copy to" dialog would have changed its words. Renamed before the first
  build. `StringResourcesTest` did not notice a key written twice; it has a test for it now (`noKeyIsThereTwice`).

### Checks

- Shared tests: `P2MutualTest` (8: two connections each way, each sees the other's days at its own level, plans
  both ways, leaving or removing one connection keeps the other and its waiting messages, a message for a missing
  connection is dropped, Turn off ends both), `P2CoachDiaryTest` (10: off by default, every level change, per
  student, independent of the student's own sharing, late and over-wide `day_sync` refused, connection ends,
  restore), `P2CopyTest` (7: entry, meal, day, week; add, replace, Undo; snapshot; hostile items cleaned),
  `ContactRolesMigrationTest` (3, on the schema 19 snapshot with foreign keys on), `P2BackupTest` (+2: both
  connections come back; a backup from before restores with nothing shared). App tests: `DaysChoiceTest` (+2),
  `DaysPickerTest` (+2, Robolectric), `CoachDiaryScreensTest` (7, Robolectric).
- Full local app CI at `24a7a70` (every step of `app-ci.yml`, in a separate checkout): **1186 tests, 0 failed,
  0 skipped** (782 shared, 404 app); the migration check, lint, the debug and release builds passed.
- Server `mvn clean verify` with this part's schema files (run from the server branch of PR #82, as before):
  **433 unit and 138 integration tests, 0 failed, 0 skipped**.
- Two emulators (Pixel 7 "Maria" and a second API 35 AVD "Anna") against the local server and its relay. Maria's
  install was updated in place (schema 19 → 20, 22 diary entries kept, `foreign_key_check` clean). Anna accepted
  Maria's invite with the full diary; Maria saw Anna's day by meal and copied: the breakfast to two days tapped in
  the calendar ("Copied to 2 days", three entries each, one batch, no food reference), one entry to today and
  Undo, the week onto next week with "Replace them" (only Wednesday changed: 6 entries became Anna's 4; Sunday and
  Monday, empty in the copied week, kept theirs). Maria shared her diary: Anna's Coach and sharing said "Maria
  shares the full diary with you", the screen showed Maria's day, "Copy day to my diary" with "Replace them"
  replaced Anna's four entries and Undo brought them back. Anna turned coach features on and invited Maria: the
  accept screen showed the notice, and afterwards each phone had two rows for the other; Anna shared daily totals,
  and Maria's "Anna's diary" showed the totals with "…so there are no foods to copy" and no copy button.
- Languages and fonts: English at 100 % and 200 % (Maria), Russian at 200 % (Anna): the coach's diary, the copy
  screen with whole weeks ("Выбрано: 1 неделя", "1 день, записей: 4", "Скопировано на 1 день"), Coach and sharing,
  the Access tab.
- TalkBack: read from the accessibility tree, not listened to. Every copy button says what it copies ("Copy
  Breakfast to my diary", "Скопировать в мой дневник: Обед"); meal names are headings; a calendar day is a check
  box with its whole date, checked for every day of a chosen week.
- **Phone: not checked** (not visible over USB).

## Part 4: the coach edits a student's diary

Branch `feat/app-coach-edits-diary`, on top of part 3's `feat/app-coach-diary-copy` (PR #85).

What was built: the student's permission "Can edit my diary" (accept screen, Coach and sharing); the messages
`diary_edit` and `diary_edit_result`; the student's day editable on the coach's phone (tap, swipe, add, clear,
"Copy a day from my diary", "Apply a template", days ahead); "Copy to students" for the coach's own entries, meals,
days, weeks and templates, to several students at once (moved here from part 3, as the prompt says); on the
student's phone "Added by / Changed by", the note on the day and its Undo; schema 21 with its migration and test;
backup format 6; P2-DESIGN.md §3.3, §3.4, §4, §4.1, new §4.4, §6. The server does not change.

### Decisions to confirm

Most important first.

1. **Decided: a coach who may edit also receives the student's days ahead (up to 366 days after today, only days
   that have entries) and the UUID of every entry**, because without the ids an edit cannot name an entry, and
   without the days ahead "replace" on next Monday could not know what is there (and the coach could not see what
   it planned). A coach without the permission gets neither, as before. When the permission ends, the coach's
   phone deletes the days ahead at once. This is more data on the coach's phone than "Full diary" alone gives.
   Confirm or change (the other choice: no days ahead, and "replace" on a day ahead only adds).
2. **Decided: the coach's changes leave the phone when their Undo snackbar is gone (about 10 seconds), not at
   once**, so that the coach's Undo sends nothing and the student never sees a change appear and vanish. A change
   whose Undo was cut short (the app was closed) goes by itself with the first poll a minute later. Until the
   student's phone answers, the entry says "Sending…". Confirm or change.
3. **Decided: "Undo changes by Maria" takes back whole batches**: every action of that coach that touched this
   day, also on its other days. A template applied to 26 days is one action, so undoing it on one day undoes all
   26; the dialog says so first ("130 entries on 26 days") and has Cancel. The prompt says "for that batch". The
   other choice is an Undo for this day only; say if you want that instead. Confirm or change.
4. **Decided: one note per coach per day**, not one per batch, because three quick edits by the coach would be
   three notes. Its Undo then takes back all of that coach's batches on the day (decision 3). Confirm or change.
5. **Decided: Undo leaves alone what the student changed since.** An entry the coach added and the student then
   edited stays; an entry the coach changed and the student changed again stays as the student left it. Otherwise
   Undo would destroy the student's own work. The snackbar says how many entries were taken back, or that nothing
   was. Confirm or change.
6. **Decided: "Added by Maria" / "Changed by Maria" disappears when the student changes the entry**, because the
   entry is then as the student wants it (`author` goes back to empty; `added_by` remembers who added it, for a
   later version that wants to show it). The prompt only says that such entries carry the label. Confirm or change.
7. **Decided: "Replace" deletes only the entries the coach's phone knows** (by their ids, from the student's last
   update), then adds. An entry the student logged a minute ago and has not sent yet stays. The other choice
   ("delete whatever is on the day when it arrives") could delete food the coach never saw. Confirm or change.
8. **Decided: turning the permission ON in Coach and sharing asks once; turning it off does not.** The accept
   screen has no extra question, because the whole screen is the consent. Confirm or change.
9. **Decided: the permission is part of the connection and ends with it**: a narrower level, "Stop sharing",
   leaving, being removed, and "Invite again" all end it, and sharing the full diary again later does not bring it
   back by itself. Confirm or change.
10. **Decided: the coach's Day tab keeps "Copy to my diary"**, now in each meal's menu and on a long press of an
    entry (a tap edits). Under the day: "Copy a day from my diary", "Apply a template", "Copy day to my diary",
    "Copy week to my diary". That is four buttons; say if it is too many. Confirm or change.
11. **Decided: "Copy a day from my diary" on a student's day adds the coach's whole day to the day that is
    open**, with Undo; entries, meals and weeks of the coach's own go through "Copy to students" in the coach's
    own diary (which also takes one student). Confirm or change.
12. **Decided: the result line is on the Students list**: "Copied to 3 students · waiting for the phone of Anna",
    one card per copy until it is closed (kept 30 days). Right after the button the snackbar says "Copying to 3
    students" with Undo. A phone that answers "editing is turned off" shows as "not applied for Vera". Confirm or
    change (the wording differs a little from the prompt's "1 waiting for Anna's phone": with one waiting student
    the count is left out).
13. **Decided: an operation the student's phone skipped stays on the coach's day with its reason until the coach
    closes it**, at most 7 days. Reasons shown: the entry is no longer there; editing is turned off; the day is
    too far away; that phone could not apply it. Confirm or change.
14. **Decided: the window for a coach's edit is 30 days back to 366 days ahead of the student's today**: back as
    far as the coach can see, ahead as far as a template can be applied. Outside it an operation is skipped as
    "the day is too far away". Confirm or change.
15. **Decided: a batch goes in messages of 100 operations** (the receiver takes up to 200), each applied and
    answered on its own. A template on 26 days with 5 foods is 2 messages. If the student takes the permission
    away between them, the first part stays applied and the rest is answered "editing is turned off"; the note on
    the student's day can undo the part that was applied. Confirm or change.
16. **Decided: backup format 6**: the permission of a contact (restored only together with the level "full") and
    who added an entry. An older app refuses such a file. What a coach's edits changed (the note and its Undo) is
    not in the backup and does not reach the student's other phones: after a restore, and on a linked phone, the
    entries and their labels are there, the note and its Undo are not. Confirm or change.
17. **Decided: the student's phone also answers a coach's `resync_request` with what it shares and allows now**,
    so a coach who restored from an old backup learns that editing was turned off (or on) meanwhile. Confirm or
    change.
18. **Decided: a coach who is no longer a contact is "your coach"** in "Added by your coach" and in the note,
    because the name went with the contact. Confirm or change.
19. **Decided: Russian texts avoid the coach's gender**: "Мария, изменения за сегодня: 3 записи", "Добавлено:
    Мария", "Отменить изменения (Мария)", because the app does not know whether to write "изменила" or "изменил".
    Please read them on the phone and say if they sound wrong.
20. **Decided: a 5th action in the selection bar ("more" → "Copy to students") only for a coach with students**,
    so the bar of everyone else is unchanged. Confirm or change.

### Checks

*Filled in below as each check is run.*
