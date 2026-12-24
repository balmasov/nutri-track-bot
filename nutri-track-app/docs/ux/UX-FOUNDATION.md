# UX foundation

Research date: 5 December 2026. Scope: the whole UI of the mobile app (Android first, Kotlin Multiplatform + Compose
Multiplatform, Material 3, EN/RU). This is research and design direction only; it contains no code.

Inputs: the product document (5 Dec 2026), `nutri-track-app/README.md`, the `nutri-track-app/shared` module, and web
research on comparable apps, platform guidance and published studies.

Revision 2: 7 December 2026, after review.

## Changelog

**Revision 2 (7 Dec 2026).** Review changes. Every new decision is **[Rec]**. The only new outside facts are the
Android Auto Backup facts in 6.5, which are **[R]**.

1. **First run leads to the first log** (5.1). The diary opens with a first-log card instead of an empty day. An
   optional kcal goal is offered right after the first entry and is now P0. Time to first log is the key metric.
2. **Backlog rebuilt by scenario** (8). P0 is a set of scenarios that work end to end, not a set of screens.
   Contradictions fixed: the recipe portion in the amount sheet, goals and the goal bars, and the dry/cooked switch
   are now all P0. A build order was added (8.1). The scenario tables in 1.3 carry a tier column.
3. **Add food opens with the keyboard closed** (3.2) when Recent has items, so the Recent rows stay visible. The U3
   and U10 budgets were recounted.
4. **Gesture conflict resolved** (3.1, 4.5). A horizontal swipe changes the day; rows have no swipe-to-delete.
   Delete is in the entry sheet, in multi-select and in a TalkBack custom action.
5. **Student invite** (3.11, 6.3, 6.5). For students the recovery phrase is deferred and optional; it is required
   only for coaches. The invite screen itself is the server opt-in, so S1 stays at 3 actions.
6. **Coach scope cut to an MVP** (3.8 to 3.10, 8): invite, a list that flags "no entries for 2+ days", a student's
   day, a plan from a template, send. Everything else is grouped as "Coach at scale" (P3). Added what happens when a
   coach, a student or a regular user loses the phone (6.5).
7. **Automatic backup is P0** (3.12, 6.5): daily local snapshots, plus an off-phone copy offered after the third
   day with entries.
8. **Downgraded to P3:** the activity log of outgoing requests, per-weekday goals and XLSX export. **Decided:**
   bundle Inter (4.2).
9. **Evidence note on action budgets** (1.1, 1.3): the speed benchmarks are vendor-run, so the budgets are design
   targets to check in testing, not acceptance criteria.

**Implementation notes (stage 3, 13 Dec 2026).** Changes made while building, without a new revision:

- *Copy and saved meals* (8.3, U8, U9): built as in 3.1 and 3.2. Copy targets any date now (the "only today" gap
  below is closed). Copies keep the source snapshot; a saved meal is logged with current values, like a repeat.
  Every copy, move, delete, save and saved-meal delete has Undo. Saved meals: log (day and meal), rename, delete.
  Add food has a Meals tab and, since S3-02, a Recipes tab (recipes with calories; a tap opens the portion sheet).
- *Tablets* (2.2, 8.3 P1): built in S3-02. Rail where the window is not compact; from 840 dp the Diary keeps Add food
  in a second pane (50/50) that logs to the day shown. Other list-detail screens (Students, the plan editor) are not.
- *Weekly report* (3.7, U17): built as drawn, plus a list of the seven days under the averages as the chart's
  text equivalent. Week start comes from the phone's region and the Android 14 preference, not from the app
  language; the Diary's week strip follows the same rule.
- *My products and My yields* (8.3, "Recipes and my data"): the two Recipes tabs are built. Editing a product changes
  it in place (diary entries keep their snapshots, so no logged day changes); delete is soft. Both have Undo.
  My yields shows each food's factor in use with its source; Edit types a factor, which measured cooks still
  outrank; Delete forgets the food's factors. Recipe detail, versions, Edit, Archive and weight-only results were
  already built in stage 2.
- *Typed shortcuts* (3.2): only a typed weight unit (g, г, oz…) makes an amount; a bare number, a count or a
  volume is searched as typed. The sheet opens on the typed amount and unit. "+350 p20" shows a quick add row,
  not in the ingredient picker. The source label on the food sheet was already there.
- *Crash reports* (5.3): the last crash's report stays on the phone; the next start offers it once; About keeps it
  with Share, Copy, Save and Delete; the screen warns that it may contain a bit of text from the app. Privacy links
  the source code.
- *Reminders* (5.4): a switch and "around 13:00" per meal, all off; "Skip if I already logged this meal" on by
  default; notifications asked on the first switch-on; inexact `setWindow` alarms (10 minutes) in the diary's zone,
  set again after a reboot, an update and a time or zone change; the text is the meal as a question ("Lunch?").
- *Export CSV* (U19): More → Backup and export → Export CSV: 7 days, 30 days, everything or two dates, the
  number of entries, then the Android share sheet. The columns are the bot's diary export; an empty cell is unknown.
- *Privacy* (3.12, 6): the sentences follow the mode (online or offline-only); the online search row opens Food
  databases. The activity log (P3 above) is built, as stage 3 asked: the requests since the app started, in memory
  only, with what each carried; requests refused in offline-only mode are not listed. The policy and source links
  of the sketch wait for published addresses.
- *Settings* (3.12): language (system, English, Русский, as the Android per-app language), units, calories eaten
  or left, theme, wallpaper colours (Android 12+), diary time zone (the phone's by default, or a chosen one).
  Lite mode is not listed yet, since the app has no lite-mode screens. In "left" mode an incomplete day reads "up
  to 550 kcal left", the same "at least" rule as 5.4.
- Count texts use the form "Copied: 2", "Deleted: 2" in both languages instead of plurals: the app's plurals are
  reserved for spoken units (5.5). (Since 24 Dec 2026 the selection bar reads "2 selected" in English, the owner's
  wording, and "Выбрано: 2" in Russian; its Delete button is named with a plural for TalkBack, "Delete 2 entries".)

**Implementation notes (S3-01, 15 Dec 2026).** Changes made while building, without a new revision
(`nutri-track-app/docs/S3-01-NOTES.md` has the open questions):

- *Dry/cooked switch* (3.3, U5, P0): built in the amount sheet. "I weighed it: raw (or dry) | cooked" for a food with
  a pair or a factor of the user's; the conversion line ("70 g dry ≈ 189 g cooked") and the factor in use with its
  source and Change (My yields for the food); a food without a factor offers Enter both weights or Type a factor,
  checked against the 0.2 to 5 range. The entry keeps the typed weight, the state, the other state's grams and the
  factor; Recent, Repeat and Edit keep the state.
- *Amounts by volume* (3.3, 5.4): an entry keeps its unit; a product measured by volume is logged and shown in ml
  ("1 serving (60 ml)"), ml also in oz mode; g and oz are offered for it only when the weight of a serving is known
  (printed on the label or typed by the user); never a guessed density. A recipe adds up grams, so such a product
  becomes an ingredient only with that weight. The amount sheet opens the same way from every entry point: Recent
  and Repeat on what was logged, a typed weight on that weight, a label product on 1 serving, else the last amount,
  else 100 g.
- *Open Food Facts ingredients* (3.5): an Open Food Facts product picked as an ingredient is copied into My products
  (source "Open Food Facts (ODbL), copied to My products"), and the copy is used from then on; the "can't be an
  ingredient" state is gone.
- *Lite mode* (3.12, 8.3): Settings lists "What to track: Full / Lite: calories and protein" (the gap noted above is
  closed). In lite mode Recent and Frequent list only energy-dense foods with a note saying so and that the search has
  all foods; the one-time diary card "Want a lighter way to log?" appears after a week of use with 3 of the last 7
  days empty. The energy-dense threshold is configuration (the bot's 250 kcal per 100 g by default).
- List rows (4.5): a trailing amount takes at most about a third of the row, so at 200 % font it wraps instead of
  squeezing the name into a column of letters.

**Owner's decision and implementation notes (S5-03 part 1, 23 Dec 2026).** Editing a day must be fast, so point 4 of
revision 2 is changed for entry rows (`nutri-track-app/docs/S5-03-NOTES.md` has the open questions):

- *Deleting is one tap on the row's bin button; there is no swipe to delete* (3.1, 4.5). The first answer of S5-03
  was a swipe to the left on the row. **The owner took it back on 24 Dec 2026**: a horizontal swipe means "another
  day" everywhere on the day again, rows included, as point 4 of revision 2 had it. In its place every entry row has
  a bin button (48 dp, "Delete <food name>" for TalkBack) that deletes at once, with Undo and no question. Several
  entries are deleted after selecting them: a long press on an entry, or "Select" in the day's menu, turns selecting
  on (check boxes; the top bar says "3 selected" and has Delete with one Undo for all, and a menu with "Copy to…",
  "Move to…", "Save as meal" and "Save as template"); Back or ✕ turns it off. The entry sheet's Delete and the row's
  TalkBack actions "Delete" and "Select" stay. A day template and a student's day that a coach may edit have the
  same bin button on their rows (no selecting there).
- *One edit sheet* (3.1). Tap a row: the amount in grams, ounces, label servings or household portions, "I weighed
  it: dry | cooked" where the food has it, with the totals following every change; **Change food** (the search, which
  keeps the meal, the time and the grams and takes the values from the new food); **Edit calories and macros** (the
  four numbers typed by hand replace the food's values in this entry only); the meal; Repeat; Delete; one Save with
  one Undo.
- *Typed values are marked.* An entry whose calories or macros were typed over a food's values says "edited" under
  its name in the day and "Typed by hand" in the sheet, where **Reset to the food's values** puts them back. A
  changed amount scales typed values; another food or another weighed state drops them. A quick add has no food, so
  it is never marked.
- *Meal menu: "Clear this meal"*, with one Undo for all its entries.

**Owner's decision and implementation notes (S5-03 part 2, 23 Dec 2026).** Day templates: a day kept under a name
and written into the diary on many days at once. They write entries, not plans: there is no "Ate" button to press
afterwards (a coach's plans of 3.10 and 3.11 stay as they are).

- *Day menu: "Save day as template"* (3.1): a name (the day's date is offered) and an optional description. The
  template is a snapshot of the day's entries by meal, with their grams, the weighed state and the values, hand
  edits included. A day without entries has nothing to save.
- *Recipes → Templates*, next to Saved meals (2.2, 2.3, 3.5): name, description, number of items, calories; "+"
  applies; the menu has Apply to days…, Edit template, Name and description, Delete (with Undo, history included).
- *Edit template* is a day: the four meals, the bin button of a row deletes with Undo, a tap opens the entry sheet of
  3.1 (amount, I weighed it, Change food, calories and macros by hand, meal), "+ Add to lunch" opens the food
  search, the meal menu has Quick add and Clear this meal. No Repeat and no "undo logging": nothing was logged.
- *Apply to days…* is one screen with three ways to say which days: **One day** (a date), **Several days** (a
  month calendar in which any number of days is tapped; every day is a check box that says its whole date),
  **By weekday** (any weekdays, from a date, **for a number of weeks** or **until a date**). Below: "If a day
  already has entries: Add to them (default) | Replace them". Above the button, one line says what will happen
  before it does: "26 days, 2,100 kcal a day", and how many of the days have entries already. More than 366 days at
  once is refused with a sentence and the button off; nothing is cut short silently.
- *After applying:* a snackbar "Applied to 26 days" with one Undo for all of it (the entries carry a batch id;
  replaced entries come back). The template keeps a history: "Applied to 26 days on Dec 23", the first and last
  day, how many of those entries are still in the diary, and **Remove these entries**, with Undo. Entries removed
  that way do not bring back what "Replace them" had taken out: that is what the snackbar's Undo was for.
- *200 % font:* the three ways wrap one under another, the calendar keeps seven columns, a dialog's description
  field has a one-word label ("Description") and "Optional" under it, because a long floating label ran into the
  field above.

**Owner's decisions and implementation notes (S5-03 part 3, 23 Dec 2026).** The names stay "coach" and "student".
Two people can be both for each other; a coach can show a student its own diary; and what one sees of the other
can be copied into one's own diary. Copies write entries at once, as templates do, and are snapshots.

- *Coach and student of each other* (3.8, 3.11): accepting the invite of one's own student is allowed. The accept
  screen says so before the consent: "Anna is your student and stays your student. After this, Anna is also your
  coach. What each of you shares with the other is set separately." Each connection has its own level, its own
  plans and its own end; the person is then in Students and under "Your coach".
- *The coach's own diary* (3.9 Access tab): a part "Your diary" with one row, "What Anna sees of your diary:
  Nothing | Daily totals | Full diary" and Change, a dialog with the three levels and Save. **Off by default** and
  per student. A sentence under it says what it allows: "Anna can see your diary, read-only, and copy from it into
  their own, if you turn this on."
- *The student's side* (3.11, Coach and sharing): a row "Coach's diary" under the coach: "Maria doesn't share it
  with you" or "Maria shares the full diary with you" with **Open**. The screen is the coach's day, read-only, by
  meal, with the diary's date navigation and "Last update received …". With daily totals only, a line says why
  nothing can be copied.
- *Copy to my diary:* on every entry and every meal of a day shared with the full diary (an icon button whose
  label says what it copies: "Copy Oatmeal to my diary"), and under the day "Copy day to my diary" and "Copy week
  to my diary". The coach has the same on a student's Day tab. All of them open the days screen of the templates
  with what is copied named on top (name, number of entries, calories): one day, several days or weekdays, add or
  replace, the line that says what will happen, and afterwards "Copied to 3 days" with one Undo. **A week goes onto
  whole weeks:** the calendar marks a week when any of its days is tapped, each day of the week lands on the same
  weekday, and a day with nothing in the copied week leaves its day alone, also with "Replace them".
- *Nothing is sent by a copy:* the other person does not see that something was copied. Copying into **another
  person's** diary (the coach to several students) comes with part 4, because it needs the student's permission to
  edit.

**Owner's decisions and implementation notes (S5-03 part 4, 23–24 Dec 2026).** A coach can edit a student's diary
when the student allows it. The permission is the student's, separate from what the coach can see, and everything
a coach does there is visible and can be taken back.

- *The permission* (3.11): "Can edit my diary", a tick on the accept screen and a switch in Coach and sharing,
  next to the level. **Never ticked for the student**, only available with "Full diary" (otherwise it says "Needs
  "Full diary"."), and under it what it allows: "Maria can add, change and delete entries in your diary, on any
  day. Every change is marked with the name Maria. You can undo it, and you can turn this off at any time."
  Turning it on in Coach and sharing asks once ("Let Maria edit your diary?" · Allow / Cancel); turning it off is
  one tap and counts at once.
- *The coach's side* (3.9 Day tab): with the permission the student's day looks and is edited like a day template.
  Tap an entry for the edit sheet (amount, another food, calories and macros, the meal), its bin button to delete,
  "Add to breakfast" with the search, "Quick add" and "Clear this meal" in the meal's menu; every change has the
  Undo snackbar. Under the day: "Copy a day from my diary" and "Apply a template". The date navigation goes on to
  the days ahead (up to 366), for planning. "Copy to my diary" stays: in the meal's menu and on a long press of an
  entry (and as an accessibility action). A line says whose permission it is: "Anna lets you edit this diary. …
  Anna sees every change and can undo it."
- *On its way and not applied:* an entry the student's phone has not confirmed says "Sending…". What that phone
  did not apply is listed on the day with its reason, "Not deleted: Porridge (the entry is no longer there)",
  until the coach closes the line. The Undo of the coach's snackbar sends nothing: a change leaves the phone when
  its Undo is gone. After the student turned editing off the day is read-only, and the same card stands above it
  with everything that was not applied, on any day: "Dec 23 · Not deleted: Bananas (editing is turned off)". It
  shows at most 5 lines, then "And 2 more", and "Close all" when there is more than one.
- *Several students:* "Copy to students" in the coach's own day menu, meal menu and selection ("more"), "Copy this
  week to students" in the day menu, "Apply to students" in a day template. First "Which students?" (ticks, a
  search by name, the count, Next); a student who has not allowed editing is shown and cannot be ticked: "Anna
  hasn't allowed editing". Then the days screen of the templates with add or replace; its line "Days that already
  have entries: 2" counts a day when at least one of the chosen students has entries on it, from what their phones
  shared. Afterwards the Students list
  says "Copied to 3 students · waiting for the phone of Anna" until it is closed.
- *The student's side* (3.1): an entry a coach added or last changed says "Added by Maria" or "Changed by Maria"
  under its name; after the student changes it, it is the student's own and says nothing. The day has a note,
  "Maria changed 3 entries today", with "Undo changes by Maria" and a close button that keeps the changes. When
  the same action of the coach also changed other days (a template on 26 days), Undo asks first and says how many
  entries on how many days go. Entries the student changed since stay as they are.
- *The Access tab* of a student who shares the full diary says whether editing is allowed, and that the student
  turns it on.

## How to read this document

Every statement that comes from outside is tagged with how well it was checked:

| Tag | Meaning |
|---|---|
| **[V]** | Verified: read on the source page and confirmed by a three-vote adversarial check. |
| **[R]** | Read once on the fetched source page (or its public source code / PDF). Not adversarially checked. |
| **[S]** | Seen only in a search-result snippet; the page blocked automated reading. Treat as a lead, not a fact. |
| **[Rec]** | Our own recommendation or inference. Not a sourced fact. |

Limits that apply to the whole document:

- **Screenshots are links, not images.** A "screenshot reference" is a public page or image URL plus what to look at.
  The images themselves were not opened during research, so each description comes from the page's caption or
  surrounding text.
- **Quotes are short excerpts returned by a page reader.** Re-check wording on the source before reusing a quote
  verbatim elsewhere.
- **Tap counts are vendor-published**, not measured by us. MacroFactor ranks itself first in its own benchmark, and a
  competitor's benchmark reverses the order.
- **Several help centres block automated reading** (MyFitnessPal, Cronometer, Lose It!, Yazio, FatSecret support
  sites; `m3.material.io`). Facts about those products are mostly **[S]**; Material facts come from
  `developer.android.com` and the androidx source instead.
- **Coach tools are documented for the web.** No source describes a coach-side client list on a phone in any detail.
  The data operations transfer; the touch interactions are ours to design.
- **App UIs change.** Each source carries its date where one was shown.
- Nothing here is legal advice.

## Constraints from the product document and `shared`

These shape every screen, so they come first.

**From the product document:**

- No account. Data lives on the phone. With coach mode and device sync off, the app never contacts our server.
- The only default network calls go to the NutriTrack server: food search and the barcode lookup, which send only the
  typed name or the barcode number. Offline-only mode (More → Food databases) turns them off. *(Updated in app stage 2,
  S2-04: our server asks Open Food Facts, and its answers are kept on the phone.)*
- *(S5-02)* Two other hosts are contacted, and only while our server cannot be reached: GitHub, for a food database
  the user chose to download, and Open Food Facts, for the barcode or the name of a lookup that would otherwise end
  with "couldn't reach the server". Each sees the phone's IP address and that one thing. The first direct lookup says
  so in one line, Privacy has a switch for it (on by default), and offline-only mode makes neither call.
- *(S5-02)* The basic foods come inside the app, so search works at the first start with no network.
- No body weight, no BMI, no "good/bad food" judgments. Goals are kcal and macros only.
- Market is the USA first; Russia is deferred. The UI still ships in EN and RU, with grams and ounces.
- Everyone starts as a regular user. Coach mode is a settings toggle. One person can be a coach and a student at once.
- The student chooses one of four access levels and can narrow or revoke it at any time.
- A coach with 30 or more students is the main case. Phone and tablet only; no web panel.

**What `shared` already does (the UI can call it today):**

| Area | Behaviour the UI can rely on |
|---|---|
| Default meal | Before 10:30 breakfast, before 15:00 lunch, before 21:00 dinner, otherwise snack (`Meal.forLocalTime`). |
| Meals | Four fixed meals: breakfast, lunch, dinner, snack. |
| Logging | By grams, by label servings, by recipe portion, or quick add of kcal and macros. Each entry stores a nutrient snapshot. |
| Undo | One undo per logging action, valid for 5 minutes (`UNDO_MINUTES`). Delete is a soft delete. |
| Repeat | Recent (10) and Frequent (5 over 30 days) lists carry the last-used amount (`RepeatCandidate.grams`). |
| Copy | Copy a meal, a whole day or chosen entries to **any date** (snapshots kept); move and delete several entries; saved meals (save, log on any date, rename, delete), all with Undo. |
| Search | The user's recipes first, then generic FDC foods; raw and cooked variants both on page one; branded only for a brand word; typo fallback. |
| Raw and cooked | Yield factor by priority: measured (median of the last 3) → manual → USDA reference → none ("weigh once"). The factor carries its source and date. |
| Recipes | Versions move draft → cooking → ready; a ready version never changes. Cookware has a stored tare. Portions by cooked grams, fraction, or raw-equivalent grams. Weight-only recipes. |
| Barcode | On the phone: own products → FDC Branded → cached OFF; then our server (online mode only), which knows FDC Branded and OFF; when our server is not there, the offer to download the databases and then Open Food Facts asked by the phone (S5-02, `LookupFallback`). Own products come first so that a product entered from its label is what the next scan finds. An 8-digit code is tried as EAN-8, then UPC-E. |
| Label entry | Four values per serving or per 100 g; an Atwater check (within max(15 %, 20 kcal)) that the user may override. |
| Unknown values | A nutrient can be unknown (`null`, never 0); day totals carry an `incomplete` flag. |
| Lite mode | Log only energy-dense foods; the day shows kcal and protein only. A one-time offer rule exists. |
| Units | Storage is always grams; display is g or oz. |

**What `shared` does not do yet.** Each item below is a domain task that the screens depend on; they appear in the
backlog as "Domain".

- No goals at all: there is no kcal or macro goal in the profile or database.
- ~~Copy targets only today; there is no copy to an arbitrary date.~~ Done in stage 3: `DiaryService.copy(from, meal, to, toMeal)`.
- Diary entries snapshot kcal, protein, fat and carbs only. Fibre, sugars and sodium exist on foods but are not
  carried into the diary.
- Only one unfinished recipe version can exist; starting another silently drops the previous one.
- Reminders, export and the weekly report were not ported from the bot.
- Nothing exists for coach mode, plans, templates, groups, invites, access levels, sync, keys or backup.

---

## 1. Core scenarios and how to make each one fast

### 1.1 What the evidence says about speed

**Logging friction is the main reason people stop.**

- In a primary-care trial of MyFitnessPal (n = 212), median logins fell from 8 in month 1 to 1 in month 2 and 0 from
  month 3. Of 58 respondents, 84 % called logging tedious. **[R]**
  [Laing et al., Ann Intern Med 2014](https://pmc.ncbi.nlm.nih.gov/articles/PMC4422872)
- In a 24-week study, fewer than half the sample were still tracking after week 10. A simple frequency measure (days with at
  least two eating occasions logged) explained the most variance in weight loss. **[R]**
  [Turner-McGrievy et al., 2019](https://pmc.ncbi.nlm.nih.gov/articles/PMC6856872)
- Of 189,770 people who downloaded a photo food-logging app, 2.58 % became active users, and about 69 % never
  submitted a valid entry. Abandonment mostly happens at or before the first log. **[R]**
  ["The Eatery" cohort study, 2014](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4004142/)
- Homemade food is much harder to log than packaged food: ease 4.6 of 7 against 6.5 for packaged. Journals therefore
  nudge people toward packaged food. **[R]**
  [Cordeiro et al., CHI 2015](https://pmc.ncbi.nlm.nih.gov/articles/PMC4755274/)
- Most foods are repeats within days. In one vendor test, most entries were repeats by day 5, and apps with unsorted
  recent lists became tedious after 50 logged foods. **[V]** (vendor-run test)
  [MyNetDiary, Jan 2026](https://www.mynetdiary.com/which-calorie-tracker-app-is-the-fastest.html)

The homemade-food gap is this product's reason to exist, so recipe and raw/cooked flows get the same speed budget as
packaged food.

**Published action counts.** MacroFactor's Food Logging Speed Index counts discrete actions on the shortest path for
four tasks. **[V]** [2025 edition](https://macrofactor.com/fastest-food-logger-2025/),
[2024 edition](https://macrofactor.com/fastest-food-logger/)

| Task | MacroFactor (Oct 2025) | Others, by MacroFactor's count |
|---|---|---|
| Search and log two foods, non-default serving, three-digit amount | 10 | MyNetDiary 11, Lose It! 13, MyFitnessPal 15, Yazio 16 |
| Multi-add two foods at default serving | 6 | Lose It! and MyNetDiary 7, Lifesum, FatSecret and Carbon 8 |
| Barcode scan, non-default serving and amount | 5 | MyFitnessPal, Cronometer, MyNetDiary, Lose It! 7; FatSecret 8; Lifesum 9 |
| Quick add of calories | 3 | Lose It!, Carbon, MyFitnessPal 5; Cronometer, Lifesum 7 |

Caveats: MacroFactor designed the tasks and ranks itself first. Some actions are excluded from its count. MyNetDiary's
own 7-day test put MyNetDiary first (711 actions for 127 entries, 5.6 per food) and MacroFactor at 877. **[V]** Use the
numbers as a range for "best in class" (about 5 actions per searched food, 5 for a barcode log, 3 for a quick add),
not as a ranking.

**How strong this evidence is.** Every action count above comes from a vendor testing its own product against
competitors, and each vendor's test puts itself first. No independent replication was found. The **[V]** tag means
we confirmed what the vendor published, not that the numbers are right. The studies on abandonment (Laing, Turner-
McGrievy, "The Eatery") are independent, but they show that logging effort matters, not how many taps are acceptable.
**[Rec]**

**Patterns the fast apps share:**

- **Return to search after each add.** MacroFactor's default "speed mode" returns to the search flow after a food is
  added; its "context mode" shows the meal first and costs 3 more actions per search task. **[V]**
- **Multi-add as the default action.** **[R]**
  [MacroFactor logger settings](https://help.macrofactorapp.com/en/articles/219-how-to-configure-your-food-logger)
- **Suggestions before typing.** MacroFactor shows "hourly go-tos" ranked by recency and frequency for the hour being
  logged, with favourites on top. **[R]**
  [MacroFactor, how to log food](https://help.macrofactorapp.com/en/articles/215-how-to-log-food-in-macrofactor)
- **Amount field preselected** when the food detail opens, with common servings in thumb reach. **[R]**
  [MacroFactor timeline logger](https://macrofactor.com/timeline-based-food-logger/)
- **Multi-add only helps if the remembered amount is right.** **[V]** (vendor statement, 2025 edition)
- **Copy at entry, meal and day level.** Cronometer copies a day from the overflow menu and one entry by swipe; meal
  copy is a paid feature there. **[V]** [Cronometer, Sept 2024](https://cronometer.com/blog/log-food-fast).
  MacroFactor pastes to now, today, tomorrow, or several dates picked on a calendar. **[R]**
  [MacroFactor copy and paste](https://help.macrofactorapp.com/en/articles/95-copy-and-paste)
- **"Same as yesterday".** Lifesum lists what you logged for that meal on previous dates when you open the meal's
  search. **[R]**
  [Lifesum](https://help.lifesum.com/en/article/find-your-recently-tracked-meals-with-same-as-yesterday-android-1n01rbm/)

Not found in any official source: a meal-based app that documents preselecting the meal by time of day, or one that
documents remembering the last-used serving. `shared` already does both, which is an advantage to surface.

### 1.2 How competitors handle raw and cooked food, and pots

| App | What it does | Tag |
|---|---|---|
| MacroFactor | Advises weighing raw and logging the raw entry. For batch recipes the user notes the pot's weight, weighs the full pot, subtracts by hand and types the total. Pot weights are to be kept "as a note in your phone" or on paper. | **[V]** [tips](https://help.macrofactorapp.com/en/articles/229-tips-for-logging-food-more-accurately), **[R]** [recipes](https://help.macrofactorapp.com/en/articles/223-tips-for-creating-recipes-for-dishes-comprised-of-multiple-servings) |
| Cronometer | Recipes have "set cooked recipe weight", which adds the cooked weight as a serving option. | **[R]** that it exists ([blog, 2022](https://cronometer.com/blog/how-to-recipes)); details **[S]** |
| Yazio | Advises weighing raw. Users have open requests for a final cooked weight and for weight-based recipe portions. | **[S]** |
| Lifesum | Advises weighing food as purchased and adding "raw" or "cooked" to the search. | **[R]** [Lifesum](https://help.lifesum.com/en/article/when-and-how-should-i-weigh-the-food-that-i-eat-h811e2/) |
| Lose It! | Recipes by number of servings only. | **[S]** |
| Waistline, OpenNutriTracker, Energize | Recipes or meals exist (not in Energize); none mentions cooked weight, yield or tare. | **[R]** |

No app we could check stores a cookware tare or converts raw to cooked with a yield factor. "No such feature" is an
inference from documentation that does not mention it, not a vendor statement.

### 1.3 Our scenarios and action budgets

Budgets below are our targets **[Rec]**. An "action" is a tap or a scan; typed digits are counted separately as
"+ typing". They are not directly comparable with the vendor counts above, whose counting rules differ.

**Budgets are design targets, not acceptance criteria [Rec].** The evidence behind them is vendor-run (1.1). Use a
budget to compare designs and to spot a flow that grew, and check it in usability tests with real people. A flow
that misses its budget gets reviewed; it does not block a release on that ground alone. Time to first log (5.1) is
the one speed measure we treat as a goal for the product.

The **Tier** column says in which backlog tier (section 8) the scenario must work end to end.

**User scenarios**

| # | Scenario | Path | Budget | Tier |
|---|---|---|---|---|
| U0 | First log after install | Welcome → Start → first-log card → (as U3, U5 or U7) | Start + that path | P0 |
| U1 | Log a food I eat often, same amount | Add → tap "+" on the Recent row | 2 | P0 |
| U2 | Log a food I eat often, different amount | Add → tap the row → type amount → Log | 3 + typing | P0 |
| U3 | Search and log a new food | Add → tap search → type name → tap result → type amount → Log | 4 + typing | P0 |
| U4 | Add several foods to one meal | As U3, then stay in search; each further food 2 + typing; Done | 2 per extra food | P0 |
| U5 | Scan a packaged product | Scan icon → (auto-detect) → type amount or accept serving → Log | 2 + typing | P0 |
| U6 | Product not found | Scan → "Add from label" → name, serving, 4 values → Save and log | one form | P0 |
| U7 | Quick add calories | Add → Quick add → type kcal → Log | 3 + typing | P0 |
| U8 | Repeat yesterday's breakfast | Breakfast header menu → "Copy from yesterday" | 2 | P1 |
| U9 | Log a saved meal | Add → Meals tab → tap "+" | 3 | P1 |
| U10 | Log cooked rice by its dry weight | Add → tap search → type "rice" → tap result → switch "weighed: dry" → type → Log | 5 + typing (4 once the switch is remembered) | P0 |
| U11 | Cook a pot of soup | Recipes → New → add ingredients → pick pot → (cook) → type scale weight | see 3.5 | P0 |
| U12 | Eat a portion from the pot | Add → Recipes tab → tap recipe → type cooked grams → Log | 4 + typing | P0 |
| U13 | Cook the same soup again | Recipe → "Cook again" → adjust grams if needed → type scale weight | 3 + typing | P0 |
| U14 | Fix an entry | Tap entry → change amount or meal → Save | 3 + typing | P0 |
| U15 | Undo a mistake | Snackbar "Undo", or the entry's menu within 5 minutes | 1 | P0 |
| U16 | Set goals | After the first log: type kcal → Save; later More → Goals for macros | 1 + typing; one form | P0 |
| U17 | Look at my week | Report tab | 1 | P1 |
| U18 | Get my diary back on a new phone | Reinstall (system restore), or Welcome → "Restore from a backup" → pick file | 0, or 2 | P0 |
| U19 | Export to a spreadsheet | More → Backup and export → Export CSV → range → Share | 4 | P1 |

U3 and U10 include the tap that opens the keyboard, because Add food now opens with it closed (3.2). The dry/cooked
switch remembers the last state used for each food, so a repeat log of rice skips it.

**Student scenarios**

| # | Scenario | Path | Budget | Tier |
|---|---|---|---|---|
| S1 | Accept a coach invite | Open link or scan QR → choose access level → Start sharing | 3 (no recovery phrase, no separate server screen) | P2 |
| S2 | Eat what the plan says | Diary → planned meal → "Ate as planned" | 1 | P2 |
| S3 | Eat part of the plan | Planned meal → untick or edit items → Log | 2 + edits | P2 |
| S4 | Narrow or stop sharing | More → Coach → change level, or "Stop sharing" | 3 | P2 |

**Coach scenarios**

| # | Scenario | Path | Budget | Tier |
|---|---|---|---|---|
| C0 | Turn on coach mode | More → Coach mode → Turn on → save and confirm the recovery phrase | 3 + phrase check | P2 |
| C1 | See who needs attention | Students tab; students with no entries for 2+ days are listed first | 1 | P2 |
| C2 | Invite a student | Students → Invite → show QR or share link | 2 | P2 |
| C3 | Review one student's day | Tap student | 1 | P2 |
| C4 | New plan from a template | Student → Plan → New → From template → pick → Send | 5 | P2 |
| C9 | Save a plan as a template | Plan menu → Save as template → name | 3 | P2 |
| C10 | Find one student among many | Students → type in search | 1 + typing | P2 |
| C5 | New plan copied from another student | Student → Plan → New → From student → pick student → adjust → Send | 5 + edits | P3 |
| C6 | Copy a meal, day or week across plans or students | Long-press or menu → Copy → pick targets → Paste | 4 | P3 (inside one plan: P2) |
| C7 | Rescale a plan to other calories | Plan menu → Scale → type kcal → review → Apply | 4 + typing | P3 |
| C8 | Assign a template to a group | Template → Assign → pick group → start date → Send | 5 | P3 |
| C11 | Get my students back on a new phone | Restore backup → enter recovery phrase | 2 + phrase | P2 |

---

## 2. Information architecture and navigation

### 2.1 What the guidance says

- A navigation bar holds three to five same-level destinations and becomes a navigation rail on large screens. **[R]**
  [Android layout and navigation patterns](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-and-nav-patterns)
- `NavigationSuiteScaffold` shows a bar when the window's width or height is compact and a rail otherwise, switching
  at runtime. A drawer is never chosen by default. **[V]**
  [Build adaptive navigation](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation)
- A drawer is "less ideal" on phones because users must reach for the top bar. **[R]** (same Android page)
- One FAB per screen, for the single most important action; it can be extended with a label. **[R]** (same page)
- List-detail: both panes at expanded width (840 dp and up), one pane at a time below that, with state preserved on
  resize. Supporting pane: bottom sheet or below the content on compact, 50/50 on medium, 70/30 on expanded. **[R]**
  [Canonical layouts](https://developer.android.com/develop/ui/compose/layouts/adaptive/canonical-layouts)
- For apps targeting API 36, orientation and resizability locks are ignored on displays 600 dp and wider, and
  edge-to-edge cannot be opted out of. **[R]**
  [Android 16 behaviour changes](https://developer.android.com/about/versions/16/behavior-changes-16)
- In Compose Multiplatform the adaptive artifacts are still alpha (`adaptive:1.4.0-alpha01`), and the behaviour of the
  navigation suite on iOS was not verified. **[R]**
  [Compose Multiplatform adaptive layouts](https://kotlinlang.org/docs/multiplatform/compose-adaptive-layouts.html)

**What the apps do:**

- MyFitnessPal (2026): "Today" is home, with a blue "+" in the centre of the bottom bar. **[S]** Third-party coverage
  reports the store rating fell sharply after this redesign (unverified figures).
- MacroFactor: Dashboard, Food Log, Strategy and More, with a large "+" at the bottom of every primary page and a
  small "+" beside each hour. **[R]**
- Lifesum and FatSecret: a "+" inside each meal section; Lifesum also has one at the bottom of the diary. **[R]** /
  **[S]**
- Waistline uses a side drawer with eight items; OpenNutriTracker has Home, Diary, Trends, You. **[R]**
- Dual-role apps: TrueCoach switches "to client" from the profile menu on the web. **[R]**
  [TrueCoach](http://help.truecoach.co/en/articles/2919311-truecoach-from-the-client-view) Trainerize has no in-app
  switch, and coaches repeatedly ask for one because they must log out to use their own client profile. **[S]**

### 2.2 Recommended structure **[Rec]**

There is no role switch. Coach features add one destination; student features appear inside the diary. This avoids
the log-out-to-switch problem that Trainerize coaches complain about, and it matches the product rule that one person
can be both.

**Top-level destinations**

| Destination | Shown when | Contains |
|---|---|---|
| **Diary** | Always | Day view, add food, scanner, the coach's plan for the day (students) |
| **Recipes** | Always | Recipes, saved meals, day templates, my products, cookware, my yields |
| **Report** | Always | Week view, averages against goals, days logged |
| **Students** | Coach mode on | Student list, plans, templates, invites (groups later, P3) |
| **More** | Always | Goals, coach and sharing, devices and sync, backup and export, reminders, privacy, settings, about |

That is four destinations by default and five with coach mode on, inside the three-to-five range.

- **Phone:** bottom navigation bar. The Diary has one extended FAB, "Add food". A scan icon sits in the Diary's top
  bar, so a barcode log does not pass through search.
- **Tablet and landscape:** navigation rail. Students uses list-detail. The plan editor uses a supporting pane for
  day totals. The Diary puts add-food in the second pane at expanded width.
- **Add food is a full screen on phones**, not a bottom sheet, because it holds search, tabs and a keyboard. The
  amount editor that follows is a bottom sheet over it.

### 2.3 Screen map

```
Diary
├─ Day view (date strip, summary, meals, plan items)
│  ├─ Add food (search · Recent · Frequent · Recipes · Meals)
│  │  ├─ Amount sheet (food, product or recipe portion)
│  │  ├─ Quick add
│  │  └─ Scanner → amount sheet │ not found → Add from label
│  ├─ Entry sheet (edit amount, meal, delete, undo, repeat)
│  ├─ Meal menu (copy from yesterday, copy to…, save as meal)
│  ├─ Day menu (copy day, save day as template, go to date)
│  └─ Planned meal (ate as planned, edit, skip)            [student]
Recipes
├─ Recipes list → Recipe (versions, cook again, edit, log portion)
│  └─ Recipe builder: ingredients → cookware → cooked weight → result
├─ Saved meals
├─ Templates (days kept under a name) → Edit template · Apply to days
├─ My products (added from labels)
├─ Cookware (name, tare)
└─ My yields (per food: measured, manual, reference)
Report
└─ Week (daily kcal against goal, macro averages, days logged) → day
Students                                                    [coach]
├─ Student list (search, "no entries 2+ days" first)
│  └─ Student: Day · Plan · Access
│     └─ Plan editor (day, meal; copy a day inside the plan; send)
├─ Templates (save a plan as a template; new plan from one)
├─ Invite (QR, link, pending invites)
└─ later: Overview and Recipes tabs, groups, scale, cross-student copy
More
├─ Goals
├─ Coach and sharing (my coach, access level, stop sharing; coach mode toggle)
├─ Devices and sync (link a device, device list)
├─ Backup and export (automatic backup, off-phone copy, restore, recovery phrase, CSV)
├─ Reminders
├─ Privacy (what leaves this phone; the online search switch itself is in Food databases)
├─ Settings (language, units, lite mode, theme, time zone)
└─ About (licence, source code, report a problem)
First run
└─ Welcome (one screen) → Diary with the first-log card → first log → optional kcal goal
```

---

## 3. Key screens at wireframe level

Wireframes are schematic. Numbers in them are examples. Unless tagged, the layout decisions in this section are
**[Rec]**; the evidence behind them is cited beside each screen.

### 3.1 Diary (day view)

```
┌───────────────────────────────────────────┐
│ ‹  Sat, Dec 5  ›      [scan]  [⋮]         │  top bar: date, scanner, day menu
│  M   T   W   T   F  [S]  S                │  week strip; dot = day has entries
├───────────────────────────────────────────┤
│ 1,450 of 2,000 kcal            550 left   │  number first, bar second
│ ████████████████░░░░░░░│                  │  │ = goal mark
│ Protein  92 / 140 g  █████░░░             │
│ Fat      48 / 70 g   █████░░              │
│ Carbs   160 / 220 g  █████░░              │
├───────────────────────────────────────────┤
│ Breakfast                    420 kcal  ⋮  │
│  Oatmeal, dry            60 g      228    │
│  Banana                 120 g      107    │
│  + Add to breakfast                       │
│ Lunch                                  ⋮  │
│  Plan: Chicken soup 350 g · Bread 40 g    │  student with a plan
│  [ Ate as planned ]   [ Edit ]            │
│ Dinner                                    │
│  + Add to dinner                          │
│ Snack                                     │
│  + Add to snack                           │
│                              [ + Add food]│  extended FAB
└───────────────────────────────────────────┘
```

**Behaviour**

- **Date:** arrows and swipe move one day; tapping the date opens a calendar; the week strip jumps within the week.
  Cronometer uses arrows plus a calendar **[S]**; MacroFactor uses a week strip with one-tap day jumps **[R]**
  ([screenshot](https://macrofactor.com/wp-content/uploads/2023/01/calorie-calendar-banner.png): week banner).
- **Summary:** consumed against goal as text, then a linear bar with a goal mark. "Left" and "consumed" can be
  swapped in settings; MacroFactor offers the same choice. **[R]**
  [MacroFactor dashboard](https://macrofactor.com/dashboard-revamp/) Section 4 covers why bars and how over-goal
  looks.
- **No goal set:** the summary shows totals only and one line, "Set a goal", linking to Goals.
- **A coach's plan sets the goal of the day (S5-01):** the summary measures against the plan's targets and says "Goal
  from your coach's plan". It is read-only, and nothing asks for a goal on that day (neither "Set a goal" nor the
  first-run goal card). On a day without plan targets the user's own goal, or the question, is back.
- **Incomplete totals:** when `Totals.incomplete` is true, show "at least 1,450 kcal" with an info icon that lists the
  entries with unknown values.
- **Lite mode:** the summary shows kcal and protein only.
- **Meals:** always four sections in fixed order. An empty meal is one row, "+ Add to dinner".
- **FAB:** opens Add food with the meal preselected by time of day. A per-meal "+ Add" preselects that meal.
- **Entry row:** tap opens the entry sheet: amount and unit, "I weighed it", Change food, calories and macros by
  hand, meal, repeat, delete, one Save. The bin button at the end of the row deletes the entry at one tap, with Undo
  (see "Gestures" below). Long-press starts multi-select for delete, copy, move, "save as meal" or "save as
  template". An entry with values typed by hand says "edited" under its name.
- **Meal menu:** Copy from yesterday · Copy to… · Save as meal · Clear this meal (one Undo for all of it).
- **Day menu:** Select (starts multi-select with nothing selected) · Copy day from… · Save day as template (S5-03
  part 2) · Go to date.
- **While selecting:** rows show check boxes and a tap selects; the top bar is "✕ · 3 selected · Delete · ⋮" (the
  menu: Copy to… · Move to… · Save as meal · Save as template · Copy to students for a coach). Delete is at once,
  with one Undo for all. Back or ✕ ends it; taking the last entry out does not. With nothing selected the bar says
  "Select entries" and its actions are off.
- **Plan items (students):** shown inside each meal, visually distinct from logged entries. "Ate as planned" logs all
  items of that meal in one action with one Undo.
- **Unfinished recipe:** if a recipe version is in the "cooking" state, a banner sits under the summary: "Borscht is
  cooking. Enter the weight when it is done."
- **First day:** until the first entry exists, the first-log card replaces the summary (5.1).

**Gestures [Rec]**

Revision 1 used a horizontal swipe both to change the day and to delete a row. The two compete for the same motion:
a swipe that starts on a row is ambiguous, a slightly diagonal swipe meant for the day can delete food, and TalkBack
takes over one-finger swipes for its own navigation, so neither gesture reaches the app there anyway. Revision 2
therefore had no swipe on rows. S5-03 part 1 brought a swipe to the left back for one day; the owner then decided
(24 Dec 2026) that removing a dish is one tap on a button instead: **no swipe deletes anything**, and a horizontal
swipe means the day everywhere.

| Action | Touch | Without gestures (and TalkBack) |
|---|---|---|
| Previous or next day | Horizontal swipe anywhere on the day content, entry rows and their buttons included | "‹" and "›" buttons in the top bar, labelled "Previous day, Friday, December 4"; week strip; calendar |
| Delete an entry | The bin button of the row (1 tap, 48 dp); entry sheet → Delete; multi-select → Delete | The same button, named "Delete <food name>"; custom actions on the row: "Edit", "Repeat", "Delete", "Select" |
| Clear a meal | Meal menu → Clear this meal | The same menu |
| Undo | Snackbar "Undo"; entry sheet within 5 minutes | Snackbar action is focusable; its timeout extends with accessibility timeouts (4.5) |
| Select several | Long-press a row; day menu → Select | Day menu → Select; custom action "Select" on the row; "Selected" / "Not selected" is said for each row, the count when it changes |

- **A swipe means the day, and only the day.** Rows take no horizontal gesture, so a swipe that starts on an entry,
  or on its bin button, changes the day like one that starts anywhere else, and can delete nothing. Deleting is a
  tap on a button of 48 dp with Undo, so a slip costs one tap.
- **The day swipe needs a clear threshold and must not start inside a sheet or the summary bars.** Check it on
  devices with gesture navigation, whose back gesture starts at the screen edge.
- **TalkBack:** the day changes through the labelled arrows, and after a change focus moves to the date title, which
  is announced. Rows expose their actions as custom actions, which Compose documents for "swipe to dismiss or drag
  and drop". **[R]** (5.5)(https://www.yazio.com/en/food-diary) (goals at the top, per-meal "+");
[OpenNutriTracker home](https://github.com/simonoppowa/OpenNutriTracker/raw/main/docs/screenshots/1_en-US.png);
[MacroFactor food log](https://macrofactor.com/wp-content/uploads/2023/01/timeline1-2.png) (hourly timeline, for
contrast with meal sections).

### 3.2 Add food and search

```
┌───────────────────────────────────────────┐
│ ←  Add to: [Lunch ▾]            Done (2)  │  meal chip; count of items added
│ [🔍 Search foods…              ] [scan]   │
│ [Recent] [Frequent] [Recipes] [Meals]     │  tabs before typing
├───────────────────────────────────────────┤
│ Oatmeal, dry                 60 g   [+]   │  [+] logs the last-used amount
│ Chicken soup (my recipe)    350 g   [+]   │
│ Greek yogurt 2%             170 g   [+]   │
│ …                                         │
│ Quick add calories                        │
└───────────────────────────────────────────┘

After typing "rice":
│ MY RECIPES AND PRODUCTS                   │
│ Rice with vegetables · 142 kcal/100 g     │
│ FOODS                                     │
│ Rice, white, dry    [dry]    365 kcal     │  state chip; kcal per 100 g
│ Rice, white, cooked [cooked] 130 kcal     │
│ Rice, brown, dry    [dry]    367 kcal     │
│ BRANDED                                   │  only when the query has a brand word
│ Show packaged products for "rice"         │
```

**Behaviour**

- **Opens with the Recent tab and the search field visible, and the keyboard closed** until the field is tapped.
  Revision 1 opened with the keyboard up, but the keyboard covers roughly the lower half of a phone screen and hides
  most Recent rows, so U1's two actions would really be three (close the keyboard, then "+"). Repeats are the
  majority of entries after the first days (1.1), so they get the screen; a new search costs one tap. **[Rec]**
- **Exception: when Recent is empty** (the first days), the field is focused on open, because there is nothing to
  repeat yet.
- **After an add from search results**, the query is cleared and the field stays focused, so the next food can be
  typed at once (U4). After an add from Recent, the keyboard stays closed.
- Whether people expect the keyboard up is a usability-test question; if a large share does, a setting can restore
  it. **[Rec]**
- **Row "+"** logs the last-used amount in one action and shows a snackbar with Undo. Tapping the row body opens the
  amount sheet instead.
- **Stay on this screen after each add.** "Done (n)" closes it. This is MacroFactor's speed mode. **[V]**
- **Tabs:** Recent, Frequent, Recipes, Meals. In lite mode Recent and Frequent list only energy-dense items (the
  domain already filters them).
- **Result groups** follow the ranker: own recipes and products, then foods, then branded. MacroFactor groups results
  by origin (History, Custom, Common, Branded). **[R]**
  ([screenshot](https://staticfiles.gleap.io/ghelparticle/EqyM5ri6o20mjoP8TSSgC8TumGZanq7pkz8RwmA2uXyVLNV7ir0AowSw6WhYZtkUXl1jxhfkJ2i.gif))
- **State chip** on every food with a raw or cooked state: "raw", "dry", "cooked". This is the most common wrong pick
  in other apps, where the advice is to add the word to the search. **[R]** (Lifesum, above)
- **Source label** as secondary text on tap-through, not on every row: "USDA Foundation", "USDA SR Legacy", "USDA
  survey (FNDDS)", "Label (USDA Branded)", "Open Food Facts", "Added by you". Cronometer shows a source column and a
  source filter. **[R]** [Cronometer data tips, 2023](https://cronometer.com/blog/accurate-data-tips/) USDA defines
  the four data types. **[R]** [FoodData Central documentation](https://fdc.nal.usda.gov/data-documentation/)
- **No "verified" badge.** MyFitnessPal's green check and Lose It!'s checkmark mark staff-reviewed entries in
  crowd-sourced databases. **[S]** Our generic foods are all from USDA, so a badge would add nothing; the source
  label does the work.
- **No results:** show the nearest spellings, then "Scan a barcode", "Add from label" and "Quick add". Material's
  empty-state guidance suggests best-match results in place of an empty screen. **[R]**
  [Material 1 empty states](https://m1.material.io/patterns/empty-states.html)
- **Typed shortcut:** the domain parser already understands "oatmeal 60g" and "+350 p20". Typing an amount after the
  name pre-fills the amount sheet; "+350" offers a quick add row.

### 3.3 Amount sheet (food or product, with raw and cooked weight)

```
┌───────────────────────────────────────────┐
│ Rice, white                          [×]  │
│ USDA SR Legacy                            │
│                                           │
│ I weighed it:   ( dry )  ( cooked )       │  only when the food has a pair
│                                           │
│ Amount   [ 70 ]  [ g ▾ ]                  │  field selected, numeric keyboard
│ [ 50 g ] [ 70 g ] [ 100 g ] [ 1 cup ]     │  last used first, then portions
│                                           │
│ 70 g dry ≈ 189 g cooked                   │
│ ×2.7 · your measurement, Nov 12   Change  │  factor, its source, edit link
│                                           │
│ 256 kcal · P 5 g · F 0.5 g · C 56 g       │  updates while typing
│                                           │
│ Lunch ▾     Today ▾            [  Log  ]  │
└───────────────────────────────────────────┘
```

**Behaviour**

- **The amount field is selected on open** with the last-used amount, so typing replaces it. **[R]** (MacroFactor,
  above)
- **Unit picker:** g, oz, then label serving and package for products that have them, then household portions where
  the food data has them. Storage stays in grams.
- **Typing, not steppers or sliders.** NN/g: steppers are "not suitable for a large number adjustments", and sliders
  are wrong "whenever the exact value matters". **[R]**
  [Steppers](https://www.nngroup.com/articles/input-steppers/),
  [sliders](https://www.nngroup.com/articles/gui-slider-controls/) A stepper is acceptable for label servings (±½).
- **Decimal keyboard, both separators accepted.** `KeyboardType.Decimal` shows "." or "," by locale **[R]**
  [KeyboardType](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/input/KeyboardType);
  some keyboards offer only one separator **[S]**, so parsing must accept either.
- **"I weighed it"** appears only when the food has a raw/cooked pair. Switching it changes the food variant, not the
  typed number. It opens in the state last used for this food. This switch is the product's core promise, so it
  ships in P0 together with the factor line and the no-factor state; without them the switch dead-ends.
- **Factor line** always names the source: "your measurement, Nov 12" (median of the last 3), "your factor" (typed),
  or "USDA reference". "Change" opens My yields for this food.
- **No factor known:** "We don't have a cooking factor for this food yet. Weigh it once dry and once cooked, or type
  your own factor." with two actions: "Enter both weights" and "Type a factor". A typed factor outside the plausible
  range is rejected with the range shown.
- **Recipe portion variant:** the unit chips become "cooked g", "part of pot" (½, ⅓, ¼, custom) and "as raw g". The
  sheet shows which cooking it uses: "Pot of Dec 3 · 2,340 g cooked". It is P0, because "Log a portion" on the recipe
  list (P0) opens it.
- **Unknown values** show as "–", never as 0.
- **Label servings** use the stored per-serving values, so the preview matches the package.

Screenshot references:
[MacroFactor food detail](https://staticfiles.gleap.io/ghelparticle/x0vrtqKOOqiTAhYMK0qiHDkCpsL28eHg1B0rSKl45UjNeCLNhNQ2zddg4htJAZqB4wQuUMTY6Ua.gif);
[OpenNutriTracker food detail](https://github.com/simonoppowa/OpenNutriTracker/raw/main/docs/screenshots/3_en-US.png).

### 3.4 Scanner

```
┌───────────────────────────────────────────┐
│ [×]                         [torch] [123] │  close, torch, type the number
│                                           │
│            ┌─────────────────┐            │
│            │   camera view   │            │
│            └─────────────────┘            │
│   Point at the barcode                    │
├───────────────────────────────────────────┤
│ Fage Total 2% Greek Yogurt                │  result slides up as the amount sheet
│ Amount [ 1 ] [ serving (170 g) ▾ ]        │
│ 120 kcal · P 17 · F 3.5 · C 5             │
│ Lunch ▾                        [  Log  ]  │
└───────────────────────────────────────────┘
```

**Behaviour**

- **Camera permission is asked when the scanner is first opened**, after one line of in-app explanation. NN/g: ask
  when the user selects the feature; a stated reason raised grant rates by 12 % in the cited study; on Android add
  your own explanation screen first. **[R]** [NN/g permission requests](https://www.nngroup.com/articles/permission-requests/)
- **Permission denied:** no error. Show "Camera is off for this app", a button to system settings, and "Type the
  barcode" which works without the camera.
- **Detection is automatic**; there is no shutter button.
- **After Log, the scanner stays open** for the next product, with a snackbar "Logged · Undo". No competitor documents
  continuous scanning, so this is our choice and should be tested.
- **Manual entry** is always one tap away. OpenNutriTracker and Lifesum both offer it. **[R]**
- **First scan explains the network call once**, inline under the camera: "To find this product, the app sends the
  barcode number to the NutriTrack server. Nothing else is sent." It is a default network call, so it gets a visible
  disclosure in normal use (see 6.2). Never shown in offline-only mode, where nothing is sent.
- **Found locally** (own product, FDC Branded, cached OFF): no network call, and no notice.
- **Not found:** "We couldn't find 0 12345 67890 5." with "Add from label" as the main action and "Scan again".
  Cronometer and Lifesum both let the user create the product on the spot. **[R]**
  [Cronometer scanner, 2024](https://cronometer.com/blog/how-to-use-the-barcode-scanner/),
  [Lifesum scanner](https://help.lifesum.com/en/article/how-to-use-the-barcode-scanner-in-lifesum-1fk94ae/)
- **Offline or server unreachable:** "Couldn't reach the server. You can add this product from its label now, or try
  again later." Same two actions.
- **Offline-only mode:** "The app is offline-only. Add this product from its label, or switch to online search in Food
  databases."
- **Implausible data** (FDC Branded or OFF values that fail the plausibility check): show the product with "These
  values look wrong" and offer "Enter from label" as well as "Use anyway". What is entered from the label is found
  first on the next scan.

**Add from label**

```
│ Name            [ Greek yogurt 2%            ] │
│ Serving size    [ 170 g                      ] │  accepts "1/4 cup (40g)", "8 fl oz"
│ Values are per  ( serving )  ( 100 g )         │  default by locale: US serving, RU 100 g
│ Calories [120]  Fat [3.5]  Carbs [5]  Protein [17] │  order follows the label for the locale
│ ⚠ These numbers add up to 104 kcal, the label says 120. │
│   Check the values, or save as they are.       │
│                    [ Save and log ]            │
```

- **Field order follows the label the user is reading.** US labels list calories, fat, carbohydrate, protein
  ([21 CFR 101.9](https://www.law.cornell.edu/cfr/text/21/101.9)); EAEU labels list белки, жиры, углеводы per 100 g
  ([TR TS 022/2011](https://www.alta.ru/tamdoc/11sr0881/)). **[R]**
- **The mismatch warning never blocks saving.** US rounding rules (calories to the nearest 10 above 50, fat to 0.5 g
  below 5 g) make small mismatches normal. **[R]** (21 CFR 101.9)
- Open Food Facts advises contributing apps to run instant consistency checks and ask for a double-check. **[R]**
  [OFF data-quality tutorial](https://openfoodfacts.github.io/documentation/docs/Product-Opener/api/tutorials/how-to-create-data-quality-controls-in-your-app/)
- The product is saved on this phone only. Uploading to Open Food Facts is out of scope for v1.

### 3.5 Recipes with pot weight

**Recipes list**

```
│ Recipes  Saved meals  Templates  My products  Cookware  My yields │  secondary tabs
│ ⏳ Borscht · cooking since 14:20     [ Enter weight ]       │  unfinished version on top
│ Chicken soup        62 kcal/100 g · cooked Dec 3           │
│                     [ Log portion ]  [ Cook again ]        │
│ Rice with vegetables 142 kcal/100 g · cooked Nov 28        │
│                                            [ + New recipe ]│
```

**Builder (three steps, one screen each)**

```
1 Ingredients                       2 Pot                      3 Cooked weight
│ Borscht                    │      │ What is it cooked in?│   │ Put the pot on the scale │
│ [🔍 Add ingredient…  ][scan]│      │ ◉ Big red pot 1,240 g│   │ Scale shows [ 3,580 ] g  │
│ Beef, raw       500 g  ✎   │      │ ○ Frying pan    890 g│   │ − Big red pot  1,240 g   │
│ Beetroot, raw   300 g  ✎   │      │ ○ No pot (I'll enter │   │ = Food         2,340 g   │
│ Rice, dry [dry⇄cooked] 80 g│      │   the food weight)   │   │                          │
│ Raw total 1,640 g · 1,980 kcal│   │ + Add a pot          │   │ [ Save recipe ]          │
│ [ Start cooking ]          │      │ [ Next ]             │   │                          │
```

**Result**

```
│ Borscht · cooked Dec 5                       │
│ 2,340 g cooked from 1,640 g raw (×1.43)      │
│ 85 kcal per 100 g · P 5.1 · F 3.2 · C 8.4    │
│ [ Log a portion ]   [ Done ]                 │
```

**Behaviour**

- **Step 3 can happen hours after step 1.** "Start cooking" moves the version to "cooking" and leaves the builder.
  The app then shows the "cooking" banner on the Diary and the Recipes list until the weight is entered.
- **The subtraction is shown, not hidden**: scale reading, minus pot, equals food. A reading that is not more than
  the pot's tare is an inline error: "That is less than the empty pot (1,240 g). Check the scale or the pot."
- **Pots are saved once** with a name and an empty weight. MacroFactor tells users to keep these in a phone note.
  **[R]**
- **"Cook again"** copies the last ingredients and the last pot, and goes straight to "cooking". Amounts can be
  adjusted before the weight is entered.
- **"Edit"** makes a new version; the old one stays as cooked. Diary entries keep pointing at the version they were
  logged from.
- **Raw ⇄ cooked switch** on an ingredient appears only when that food has a pair.
- **Weight-only recipe** (no ingredients): the builder asks for the raw weight, then the pot, then the cooked weight.
  It gives a yield, not calories, and cannot be logged; the result screen says so.
- **A single-ingredient recipe records a measured yield** for that food. The result screen says: "Saved your rice
  factor: ×2.7. We'll use it next time you log rice."
- **Only one unfinished recipe at a time.** Starting a new one while another is unfinished must ask first: "Borscht
  is still waiting for its cooked weight. Finish it, or discard it?" Today the domain drops it silently.
- **Recipe detail** lists versions newest first, each with date, cooked weight and kcal per 100 g, plus Archive.
- **Ingredient search** reuses Add food, including the scanner.

**Later (version 2): recipe import from a URL.** Entry point is "+ New recipe → Import from a link". The screen states
before sending: "The link is sent to our import service to read the page. Nothing else is sent." The result opens as
a normal draft in step 1, with every matched ingredient editable and unmatched lines flagged, never as a finished
recipe.

### 3.6 Goals

```
│ Daily goals                                           │
│ Calories   [ 2,000 ] kcal                             │
│ Macros in  ( grams )  ( percent )                     │
│ Protein    [ 140 ] g     28 %                         │
│ Fat        [  70 ] g     32 %                         │
│ Carbs      [ 200 ] g     40 %                         │
│ Macros add up to 1,990 kcal                           │
│ Not sure what to enter? Open the USDA calculator ↗    │
```

**The first goal is asked in the diary, not here.** Right after the first entry, one card under it asks for a daily
kcal goal (5.1). This screen is where macros and later changes happen. Both are P0, together with the goal bars in
the diary summary that use them. **[Rec]**

**Behaviour**

- **The user types the goals.** The app has no body weight, so it cannot compute them. The USDA DRI calculator needs
  height and weight; link out to it. **[R]**
  [USDA DRI calculator](https://www.nal.usda.gov/human-nutrition-and-food-safety/dri-calculator)
- **Grams or percent, both free.** Everfit and Cronometer offer both **[R]**
  ([Everfit macros](https://help.everfit.io/en/articles/4578482-nutrition-coaching-macros),
  [Cronometer targets, 2024](https://cronometer.com/blog/?p=53701)); MyFitnessPal keeps grams for Premium **[S]**.
- **Every field is optional.** A kcal-only goal is valid. In lite mode only kcal and protein are shown.
- **The "add up to" line is information, not an error.** Macro grams need not equal the calorie goal.
- **Per-weekday goals are later (P3).** Waistline has per-weekday goals for free **[R]**; Everfit has training-day
  and rest-day targets **[R]**. They double the goal model and every "against goal" view for a minority need; one
  daily goal comes first. **[Rec]**
- **Goal set by a coach:** fields are read-only with "Set by your coach in the current plan", and a link to the plan.
- **No minimum-calorie warning modelled on MyFitnessPal.** In an eating-disorder study, participants read that app's
  "you are likely not eating enough" message as motivation to keep losing. **[R]**
  [Eikey 2021](https://www.cambridge.org/core/product/2D1EE739D97AB3EFC6573835E4C527BD/core-reader) Whether to show
  any neutral note for very low goals is an open question (see section 9).

### 3.7 Report (week)

```
│ ‹  Nov 30 – Dec 6  ›                          │
│ kcal per day                                  │
│  ▂  ▆  █  ▅  ▆  ▃  ·     ── goal 2,000        │  bars; goal line; empty day = dot
│  S  M  T  W  T  F  S                          │
│ Average on logged days   1,870 kcal           │
│ Protein 118 g · Fat 64 g · Carbs 201 g        │
│ Days with entries        6 of 7               │
```

- Week start follows the locale: Sunday in the US, Monday in Russia; Android 14 lets users override it. **[R]**
  [CLDR week data](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-core/supplemental/weekData.json),
  [Android 14 features](https://developer.android.com/about/versions/14/features)
- Averages are over days with entries and say so. An empty day is shown as empty, not as zero.
- "Days with entries" is a count, not a streak (see 7).
- Tapping a bar opens that day.
- No body-weight chart, by product decision.

### Coach scope: MVP first **[Rec]**

Revision 1 put a full coach suite (groups, bulk actions, cross-student copy, scaling, template propagation, tablet
grids) into one tier. That is a second product, built before any coach has used the first one. The coach side now
ships as an MVP that covers the weekly loop of one coach, and the rest waits for feedback from real coaches.

| Coach MVP (P2) | Coach at scale (P3, after MVP feedback) |
|---|---|
| Coach mode toggle with a required recovery phrase (6.5) | Groups, group chips, assign to a group |
| Invite by QR or link; pending invites; cancel | Multi-select bulk actions |
| Student list: search; students with no entries for 2+ days listed first and flagged; row adapts to access level | Other sorts; tolerance band around the plan |
| Student's day: read-only diary for a chosen day, with the plan beside it | Overview tab (week chart), Recipes tab |
| Plan editor on the phone: days, meals as dishes (foods) or targets, live totals, copy a day inside the plan | Week grid on tablets; list-detail; followed / changed / added / skipped states |
| Templates: save a plan as a template; new plan from a template or from empty | Start from another student's plan, a diary day, the previous plan |
| Send, with draft / sent / received states; edit a sent plan as a new draft | Copy across students; scale to a calorie level; "send new version" after a template edit |
| Remove a student, deleting their data from this phone | The coach's recipes inside plans; comments |

At 30 students the MVP list still works: the flag puts the few who need a look on top, and search finds anyone
else. What the coach's phone holds, and what happens when it is lost, is in 6.5.

### 3.8 Coach: student list

The wireframe shows the MVP. The group chips and extra sorts below it are P3.

```
┌───────────────────────────────────────────────────────┐
│ Students (34)                           [🔍]  [+]     │
├───────────────────────────────────────────────────────┤
│ NO ENTRIES FOR 2+ DAYS (2)                            │  flagged students first
│ Boris M.        No entries for 3 days            ⚑    │
│ Kira V.         No entries for 2 days            ⚑    │
│ EVERYONE ELSE                                         │
│ Anna K.         1,420 / 1,800 kcal  ▓▓▓▓▓▓░░   today  │
│ Dana P.         2,310 / 2,000 kcal  ▓▓▓▓▓▓▓▓│▓  today  │
│ Elena S.        Totals only · 1,650 kcal        today │  access level shown
│ Felix T.        Plans only · not sharing a diary      │
│ Gleb R.         Invite sent Dec 3 · not accepted yet  │
└───────────────────────────────────────────────────────┘
```

**What other tools do**

- **Rows and attention flags.** TrueCoach has 7-, 30- and 90-day compliance rates; a 20 % drop puts the client under
  "Needs Attention". **[R]** [TrueCoach compliance](http://help.truecoach.co/en/articles/2403738-compliance-rates)
  CoachRx has fixed chips such as "Missed 2+ Workouts in a Row" and "Less than 50 % Compliance". **[R]**
  [CoachRx](https://intercom.help/coachrx/en/articles/10047185-needs-attention-section) Coach Catalyst colours
  compliance red, yellow and green with editable thresholds (60 % and 75 %), and flags "at risk" after three inactive
  days. **[R]** [Coach Catalyst](https://help.coachcatalyst.com/en/articles/14782854-all-about-the-client-index-page)
- **Saved views.** Everfit has pre-made and custom views as tabs, with a status filter. **[R]**
  [Everfit client list, 2026](https://help.everfit.io/en/articles/16000579-manage-your-client-list) Trainerize "Smart
  Views" are rule-based segments, and a whole view can be acted on at once. **[R]**
  [Trainerize, Oct 2026](https://www.trainerize.com/blog/be-more-proactive-and-act-on-client-needs-faster-with-smart-views-in-fitmetrics/)
- **Week so far, not week end.** Trainerize's compliance score covers the current week to date. **[V]** (2019 source)
- **Coaches want faster log review**: Trainerize's ideas forum has requests titled "Faster way to view client food
  logs like a weekly meals view". **[S]**

**Behaviour [Rec]**

- **Default sort: flagged first**, then by name. Other sorts (deviation from plan today, last entry) are P3.
- **The MVP flag is one rule: no entries for 2 or more days**, from the product document. It needs at least "daily
  totals" access; a "plans only" student is never flagged. A tolerance band around the plan is P3: Trainerize lets
  coaches set "an acceptable range", and frames 75–90 % as healthy, not 100 %. **[R]**
- **Never colour alone.** A flag icon plus text ("No entries for 3 days") carries the state. Do not use red and green
  for students' intake; see 4.3.
- **The row adapts to the access level:** full diary or totals show today's kcal against the plan; "plans only" shows
  that the diary is not shared; a pending invite shows its date.
- **Later (P3): groups as filter chips** and assignment targets; a student can be in several groups.
- **Later (P3): multi-select** (long-press) for "Assign plan", "Add to group", "Remove from group". No documented
  coach tool describes bulk actions on mobile.
- **Search** filters by name as you type.
- **Empty state:** "No students yet. Invite your first student with a QR code or a link." plus the Invite button.
- **Tablet (P3):** list on the left, the selected student on the right. In the MVP a tablet shows the phone layout.

### 3.9 Coach: student detail

MVP tabs: **Day · Plan · Access**. Overview and Recipes are P3. Tabs that the access level does not allow stay
visible and explain why: "Anna shares daily totals only. Ask her to share the full diary if you need the food list."

- **Day (MVP):** the student's day view, read-only, with the same date navigation as the diary and the plan for that
  day as a toggle. With "daily totals" access it shows the totals against the plan only.
- **Later (P3), Overview:** this week's kcal per day against the plan (same chart as Report), macro averages, days
  with entries.
- **Later (P3), per-meal states:** Nutrium marks each meal as followed, changed, added or skipped, with an icon per
  state. **[R]** [Nutrium food diary analysis](https://intercom.help/nutrium/en/articles/5415241-how-to-analyze-my-clients-food-diary)
  Use the same four states with icon and text, without Nutrium's green, orange and red. On a tablet the plan becomes
  a side pane.
- **Plan (MVP):** current plan, "New plan", "Edit", "Save as template". History and "Scale" are P3.
- **Later (P3), Recipes:** the student's recipes, if shared.
- **Access:** what this student shares and since when; "Remove student", which also deletes the data held on the
  coach's phone. Since S5-03 part 3 also "Your diary": what this student sees of the coach's own diary (off by
  default), and on the Day tab "Copy to my diary" for an entry, a meal, the day and the week (full diary only).
  Since part 4 also whether the student lets the coach edit the diary; then the Day tab is editable (see the
  S5-03 part 4 note).
- **Stale data** is labelled: "Last update received Dec 4, 21:10."
- **After the student revokes:** the student stays in the list as "Stopped sharing on Dec 5", and the data is gone.

### 3.10 Coach: plan editor, copy, templates, scaling

**Phone: day view with a week strip**

```
┌───────────────────────────────────────────────────────┐
│ ←  Anna K. · Plan from Dec 8              [Send]  ⋮   │
│ [Mon][Tue][Wed][Thu][Fri][Sat][Sun]   ⧉ copy day      │
│ Day target 1,800 kcal · P 130 · F 60 · C 185          │
│ Planned     1,760 kcal · P 128 · F 58 · C 182         │
├───────────────────────────────────────────────────────┤
│ Breakfast                          410 kcal        ⋮  │
│  Oatmeal, dry                 60 g     228         ✎  │
│  Banana                      120 g     107         ✎  │
│  + Add food or recipe                                 │
│ Lunch  (targets only)   600 kcal · P 45                │  a meal can be targets, not dishes
│ Dinner                                                │
│  + Add food or recipe   + Set targets   ⧉ Paste       │
└───────────────────────────────────────────────────────┘
```

The MVP editor is this phone layout, with "copy day" limited to other days of the same plan, "Add to them" only.
Scale, cross-student copy and the tablet grid below are P3.

**Tablet (P3): week grid** (days as columns, meals as rows) with a supporting pane for the selected day's totals.

**New plan: "Start from"**

```
│ Start from                                   │
│  ○ Empty plan                                │
│  ○ A template                         ›      │
│  ○ Another student's plan             ›      │  P3
│  ○ A day from this student's diary    ›      │  P3; only if the full diary is shared
│  ○ This student's previous plan              │  P3
```

**Copy and paste (P3 beyond one plan)**

```
│ Copy Tuesday to…                             │
│ This plan:  ☑ Wed ☑ Thu ☐ Fri ☐ Sat ☐ Sun    │
│ Other students:  + Choose students or a group│
│ If the day already has meals:                │
│   ◉ Add to them   ○ Replace them             │
│                         [ Cancel ] [ Paste ] │
```

**Scale (P3)**

```
│ Scale this plan                              │
│ Now 1,800 kcal per day  →  [ 2,200 ] kcal    │
│ Every amount × 1.22, rounded to 5 g          │
│ Protein 130 → 159 g · Fat 60 → 73 · Carbs 185 → 226 │
│ ☐ Keep locked items unchanged (2)            │
│                       [ Cancel ] [ Preview ] │
```

**What other tools do**

- **Copy at three levels with a target picker.** Everfit copies a meal, a day or a week, each with a "choose where to
  paste" dialog, a "Replace existing meals" toggle, and week presets (next week, next two, next four). It is a hover
  interaction on the web and stays inside one plan. **[V]**
  [Everfit copy and paste, 2025](https://help.everfit.io/en/articles/10032081-structured-meal-plan-copy-and-paste-meal-day-week)
- **Cross-client copy exists elsewhere.** Foodzilla copies a client's plan to another client (pick client, pick start
  date). **[R]** [Foodzilla, 2026](https://foodzilla.helpscoutdocs.com/article/174-7-6-meal-time-scheduling-copying-plans)
  Nutrium imports another patient's plan and lets the coach choose which weekdays to import. **[R]**
  [Nutrium, 2018](https://nutrium.com/blog/how-to-import-meal-plans-templates-easier-more-intuitive-and-complete/)
- **Day selection first.** Nutrium starts a weekly plan by asking which days it applies to. **[V]**
- **Assignment.** Everfit assigns plan-first (one or several clients) or client-first (three actions); a plan must be
  published first; start date is the only parameter mentioned. **[V]**
- **Template propagation: three documented models.** **[R]**
  - Snapshot: an assigned copy never changes when the library plan changes (Fitsly, That Clean Life).
    [Fitsly](https://www.fitsly.com/help/article/assign-meal-plan)
  - Opt-in sync per template: Everfit "Live Sync" updates assigned clients "today and onwards"; TrueCoach "Sync" is
    locked once clients are assigned. [Everfit](https://help.everfit.io/en/articles/3366220-what-is-live-sync),
    [TrueCoach](https://help.truecoach.co/en/articles/4555142-sync-program-changes)
  - Subscription with no per-client override: Trainerize master programs, where coaches ask for overrides. **[S]**
- **Scaling.** No tool we found rescales an existing plan to a calorie level while keeping proportions. Foodzilla
  scales only at generation and does not rescale after a swap. **[R]**
  [Foodzilla auto scaling](https://foodzilla.helpscoutdocs.com/article/146-auto-scaling-in-meal-plans) Strongr Fastr
  adjusts portions automatically and warns that manual changes "may throw your meal plan off of its nutrition goals".
  **[R]** [Strongr Fastr](https://www.strongrfastr.com/help/meal_plan_tutorial) "Scale meals to client meal plan" is
  an open request at Trainerize. **[S]** This feature has no reference design; ours needs testing with coaches.
- **Live totals while building.** That Clean Life and Trainerize show daily totals updating as meals are added. **[R]**

**Behaviour [Rec]**

- **Totals are always visible**: day target above, planned total below it, updating on every edit.
- **A meal holds dishes or targets, not both.** Dishes are foods or the coach's recipes with grams. Targets are kcal
  and macros for that meal. A whole day or plan can be targets only.
- **Copy starts from a menu or long-press, never from drag alone.** WCAG 2.2 requires a single-pointer alternative
  to any drag. **[R]** [SC 2.5.7](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html) Drag to
  reorder may exist on top, with "Move up" and "Move down" in the item menu.
- **Paste defaults to "Add to them".** Replace is the explicit choice, as in Everfit.
- **Copying to other students creates or edits a draft** for each; nothing is sent until the coach taps Send.
- **Scale shows a preview before applying**, with the multiplier, the rounding rule and the new totals. Items can be
  locked (a coach may want 1 egg to stay 1 egg). Recipes scale by portion grams; the recipe itself is unchanged.
- **Draft and sent are separate states.** "Send" encrypts and queues one envelope per student. The plan then shows
  "Sent Dec 5, 18:02 · received" or "waiting for Anna's phone".
- **Editing a sent plan** edits a new draft; the student keeps the old one until the new one is sent.
- **Templates are snapshots** by default: assigning copies the template; later template edits do not change assigned
  plans. After editing a template, offer "Send this version to 12 students who have the old one". This keeps
  per-student adjustments safe, which the product document requires. It is one answer to an open product question
  (section 9).
- **Deleting a template** happens at once with "Template deleted · Undo", like every other delete (S5-01). No question
  first: the plans made from it are copies and stay.
- **Assign:** pick students, groups or both; pick a start date; the confirmation names the count: "Send to 20
  students".
- **Later (P3): the coach's recipes** used in a plan travel with it; the student sees them as "From your coach". MVP
  plans hold foods and targets only.
- **MVP subset of the rules above:** totals always visible; dishes or targets per meal; copy from a menu; draft and
  sent as separate states; editing a sent plan makes a new draft; templates are snapshots. Assign to groups, scaling
  and "send this version to 12 students" wait for P3.

### 3.11 Student side: invite, consent, plan

**Accepting an invite**

```
┌───────────────────────────────────────────────────────┐
│ Maria Petrova wants to be your coach                  │
│                                                       │
│ Choose what Maria can see:                            │
│  ◉ Nothing. I only receive plans from her.            │
│  ○ Daily totals: calories and macros per day,         │
│    without the list of foods                          │
│  ○ Full diary: what I ate, how much and when          │
│  ☐ Also my recipes                                    │
│                                                       │
│ [ See exactly what Maria will get ]                   │
│                                                       │
│ • Sent to Maria's phone, encrypted. Our server only   │
│   passes it on and cannot read it.                    │
│ • You can change or stop this at any time in          │
│   More → Coach and sharing.                           │
│ • What Maria already received stays on her phone      │
│   until her app gets your stop request.               │
│ • This is the first time this app connects to our     │
│   server. It sees a random ID, not your name.         │
│   [ What our server sees ]                            │
│                                                       │
│        [ Not now ]            [ Start sharing ]       │
└───────────────────────────────────────────────────────┘
```

**Action count (S1) [Rec].** Open the link or scan the QR (1), choose a level (1, or 0 if "Nothing" is kept),
"Start sharing" (1): 3 actions. Revision 1 also routed the student through the separate "Turn on" screen (6.3) and
then straight into the recovery phrase, which made the real path about 3 + 1 + a phrase check. Now:

- **This screen is the server opt-in for students.** It carries the short "server sees" line and a "What our server
  sees" link to the same details as 6.3. Tapping "Start sharing" is the affirmative action that turns the server on.
- **No recovery phrase during the invite.** For a student it is deferred and optional (6.5). A student who loses the
  phone gets the diary back from the backup (6.5) and is re-invited by the coach in one tap ("Invite again").

- **The least-sharing option is preselected.** The FTC's dark-patterns report lists defaults that "maximize data
  collection and sharing" and unequal button prominence as deceptive. **[R]**
  [FTC, 2022](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf)
- **"Not now" and "Start sharing" have equal weight.**
- **"See exactly what Maria will get"** opens a preview built from the student's real last few days at the chosen
  level. Apple Health Sharing lets the sharer pick topics but documents no preview step **[R]**
  ([Apple](https://support.apple.com/guide/iphone/share-your-health-data-iph5ede58c3d/ios)); the product document
  requires one.
- **Everfit is the closest precedent**: the client must approve the coach's access to nutrition data and can change
  it in "Data Sharing Preferences" at any time; the coach is notified. It has one scope, not four. **[R]**
  [Everfit data sharing, 2026](https://help.everfit.io/en/articles/13713097-client-app-data-sharing-preferences)
  ([screenshot](https://help.everfit.io/en/articles/13713097-client-app-data-sharing-preferences): first image shows
  the request prompt, second the preferences screen). Cronometer's sharing with a professional is all-or-nothing.
  **[R]**
- **This is also the screen that turns the server on** for a user who has never used it, and it says so (6.3).

**Coach and sharing (in More)**

```
│ Your coach: Maria Petrova · since Dec 5        │
│ She can see:  Daily totals            [Change] │
│ Last sent:    today, 13:02                     │
│ [ Stop sharing ]   [ Stop and leave coach ]    │
```

- Changing or stopping takes the same number of steps as granting, with no extra "are you sure" beyond one plain
  confirmation. The EDPB names extra steps on the protective path as a deceptive pattern. **[R]**
  [EDPB Guidelines 03/2022](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf)
- After stopping: "Sharing stopped. Maria's app will delete your data when it next connects."
- **The plan in the diary** is described in 3.1. "Ate as planned" must be undoable like any log.

### 3.12 Settings and privacy

**More**

```
│ Goals                      2,000 kcal · 140 / 70 / 200 │
│ Coach and sharing          Not connected               │
│ Devices and sync           Off                         │
│ Backup and export          Automatic · this phone only │
│ Reminders                  Off                         │
│ Privacy                    Everything stays on this phone │
│ Settings                   English · grams             │
│ About                                                  │
```

Every row shows its current state, so the privacy posture is visible without opening anything.

**Privacy**

```
│ What leaves this phone                                 │
│                                                        │
│ Right now: the food names and barcode numbers you look │
│ up, to the NutriTrack server.                          │
│                                                        │
│ Search online (in Food databases)               [ on ] │
│   Sends the food name or barcode number to the         │
│   NutriTrack server when it is not on this phone.      │
│ Look up Open Food Facts directly when our              │
│ server is down (S5-02)                          [ on ] │
│   Open Food Facts then sees your IP address and the    │
│   barcode or food name you looked up.                  │
│ Copy of my diary off this phone                [ off ] │
│   Where: not set. See Backup.                          │
│ Coach features                                 [ off ] │
│ Sync between my devices                        [ off ] │
│                                                        │
│ No account. No analytics. No ads. No crash reports     │
│ unless you send one yourself.                          │
│ Read the privacy policy · See the source code          │
```

Section 6 gives the reasoning and the wording. An activity log of every outgoing request (Revision 1) is P3: it has
no precedent we found, and while the only default calls are food search and barcode lookups on our server, the line
"Right now: the food names and barcode numbers you look up" says the same thing. Revisit it when the server features ship. **[Rec]**

**Settings:** language (system, English, Русский), units (g, oz), lite mode, theme (system, light, dark; dynamic
colour on or off), "show calories left or eaten", diary time zone.

**Backup and export (P0 except export) [Rec]**

```
│ Backup                                                 │
│ Automatic backup                               [ on ]  │
│   Every day, on this phone. Last: today, 03:10         │
│ Copy off this phone                                    │
│   Not set. If you lose this phone, your diary is lost. │
│   [ Choose where ]                                     │
│ Back up now · Restore from a backup                    │
│                                                        │
│ Recovery phrase           Not needed yet               │
│ Export CSV                                          ›  │
```

- **Automatic backup is on by default and needs no setup.** It protects against a bad update, a corrupted database
  or a mistaken bulk delete. On its own it does not survive a lost phone, and the screen says so.
- **The off-phone copy** is offered once, after the third day with entries, and is always available here. Options
  and wording are in 6.5. The More row then reads, for example, "Automatic · copy in your folder, today".
- **A failed write** shows on the More row and here ("Couldn't save the copy to the chosen folder. Your diary is
  safe on this phone. [Fix]"), never as a pop-up.
- **Export:** CSV with a date range in P1; XLSX is P3, since every spreadsheet app opens CSV.

**Reminders:** off by default; one row per meal with a time; "Skip if I already logged this meal".

**About:** version, licence, source link, "Report a problem" (see 5.3).

---

## 4. Visual style

### 4.1 Theme and colour

**What the guidance says**

- Material 3 derives a scheme from one source colour into five key colours with tonal palettes; assign colours through
  roles, not hard-coded values. Build a light and a dark scheme. **[R]**
  [Android colour guide](https://developer.android.com/design/ui/mobile/guides/styles/color)
- Dynamic colour (Android 12 and later) takes the source colour from the wallpaper. Android "strongly recommends" a
  static scheme as a fallback; without one the system falls back to baseline purple. **[R]** (same page)
- The only built-in semantic colour is `error`. Other semantic colours (ours: the three macros) are custom colours,
  to be used sparingly and consistently. **[R]** (same page)
- Red and green patterns "are not accessible to users with certain kinds of color blindness", and colour must never
  be the only indicator. **[R]** (same page)
- Five surface-container roles form an emphasis ladder (Lowest to Highest). Since material3 1.3.0, components use
  these roles instead of tonal elevation. **[R]**
  [ColorScheme reference](https://developer.android.com/reference/kotlin/androidx/compose/material3/ColorScheme),
  [material3 release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3)
- `outline` is for boundaries that need contrast; `outlineVariant` is for decorative dividers. **[R]**
- Material Theme Builder generates the scheme from a source colour and exports Compose `Color.kt` and `Theme.kt`.
  **[R]** [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3)
  ([figure](https://developer.android.com/static/develop/ui/compose/images/m3-light.png): full light scheme)
- Compose Multiplatform has no built-in high-contrast support on iOS. **[R]**
  [CMP iOS accessibility](https://kotlinlang.org/docs/multiplatform/compose-ios-accessibility.html)

**Recommendation [Rec]**

- **One brand source colour, static scheme by default, dynamic colour as a setting.** A static default keeps data
  colours predictable and gives iOS the same look later. The brand hue itself is open (section 9); a calm green or
  teal fits food without implying "diet".
- **Roles:**

| Element | Role |
|---|---|
| Screen background | `surface` |
| Summary card, meal sections | `surfaceContainerLow` |
| Sheets (amount, entry) | `surfaceContainer` / component default |
| "Add food" FAB, primary buttons | `primary` / `primaryContainer` |
| Filter chips, tabs | `secondaryContainer` |
| Calorie bar fill | `primary` |
| Bar track | `surfaceContainerHighest` |
| Goal mark | `onSurface` |
| Dividers | `outlineVariant` |
| Validation errors, failed sends | `error` (and only these) |

- **`error` never marks food.** It is for invalid input, a failed send, a restore that did not work.

### 4.2 Typography and numbers

- The Material 3 type scale has 15 styles. Default sizes in sp (size/line height): display 57/64, 45/52, 36/44;
  headline 32/40, 28/36, 24/32; title 22/28, 16/24, 14/20; body 16/24, 14/20, 12/16; label 14/20, 12/16, 11/16.
  **[R]** [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3)
  ([figure](https://developer.android.com/static/develop/ui/compose/images/m3-typography.png))
- Headline styles are documented for "short, important text or numerals". **[R]**
  [Typography reference](https://developer.android.com/reference/kotlin/androidx/compose/material3/Typography)
- Tabular figures are enabled with `fontFeatureSettings = "tnum"`. **[R]**
  [TextStyle](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/TextStyle) Whether iOS honours
  it in Compose Multiplatform was not verified.
- Fonts with confirmed tabular figures and Cyrillic, under the Open Font License: Inter and Manrope. **[R]**
  [Inter](https://github.com/rsms/inter), [Manrope](https://github.com/googlefonts/manrope) Roboto's tabular figures
  were not verified. Google Sans Flex lists no Cyrillic subset.
- Fonts can be bundled in `composeResources/font` and then render the same on Android and iOS. **[R]**
  [CMP resources](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html)

**Recommendation [Rec]**

| Use | Style |
|---|---|
| Day's calorie number | `headlineMedium` (28/36), tabular |
| Screen titles | `titleLarge` |
| Meal headers, card titles | `titleMedium` |
| Entry name, list rows | `bodyLarge` |
| Amounts, kcal in rows, macro lines | `bodyMedium`, tabular |
| Source labels, hints | `bodySmall` |
| Chips, buttons, unit labels | `labelLarge` |

- **All numbers that sit in columns use tabular figures**, right-aligned: amounts, kcal, macros, plan totals.
- **Font: bundle Inter from the first screen (decided in Revision 2).** It has confirmed tabular figures and
  Cyrillic under the Open Font License **[R]**, renders the same on Android and iOS from `composeResources/font`
  **[R]**, and avoids re-laying out every screen if Roboto's `tnum` turns out not to work or when iOS starts. Ship
  only the weights in use (Regular, Medium, SemiBold) and subset to Latin and Cyrillic; check the APK size cost on
  the first build. **[Rec]**
- **Use about nine of the 15 styles.** Android's guide notes a product "will likely not need all 15".

### 4.3 Calories and macros: bars, not rings

**Evidence**

- People read position and length more accurately than angle and area. **[R]**
  [Cleveland and McGill, Science 1985](https://web.cs.dal.ca/~sbrooks/csci4166-6406/seminars/readings/Cleveland_GraphicalPerception_Science85.pdf);
  replicated by [Heer and Bostock, CHI 2010](https://idl.cs.washington.edu/files/2010-MTurk-CHI.pdf)
- Donuts are no worse than pies, both are less accurate than bars, and nested rings are "problematic". **[R]**
  [Skau and Kosara, EuroVis 2016](https://media.eagereyes.org/papers/2016/Skau-EuroVis-2016.pdf)
- A bullet graph (bar, target mark, optional ranges) is designed for progress against a target and "supports more
  efficient reading than radial meters". The bar can pass the mark. **[R]**
  [Few, Bullet Graph Design Specification](https://www.perceptualedge.com/articles/misc/Bullet_Graph_Design_Spec.pdf)
  (figure on p. 1)
- NN/g: gauges and pies "do not convey well quantitative relationships"; stacked bars are hard to read. **[R]**
  [NN/g dashboards](https://www.nngroup.com/articles/dashboards-preattentive/)
  ([figure](https://media.nngroup.com/media/editor/2017/06/06/klipfolio.png): radial gauge next to bullet charts)
- Apple forbids copying its Activity rings: "Don't replicate or modify Activity rings for other purposes." **[R]**
  [Apple HIG](https://developer.apple.com/design/human-interface-guidelines/activity-rings) A calorie ring would need
  to look clearly different on iOS.
- Compose's determinate indicators take progress from 0.0 to 1.0, so "over goal" cannot be shown with the stock
  component. Defaults: 4 dp track, 4 dp gap, 4 dp stop mark. **[R]**
  [Progress indicators](https://developer.android.com/develop/ui/compose/components/progress)
- No research was found on "remaining" against "consumed" framing. MacroFactor lets the user choose. **[R]**

**Over-goal and judgment**

- In a study of women with eating-disorder behaviours, participants "felt guilt, embarrassment and shame over
  exceeding their calorie budget and being shown red visualisations", and "users see the red number regardless of
  whether they exceed their daily allotment by 1 or 1000 calories". Green under-budget feedback felt rewarding, which
  reinforced restriction. **[R]**
  [Eikey, BJPsych Open 2021](https://www.cambridge.org/core/product/2D1EE739D97AB3EFC6573835E4C527BD/core-reader)
- Some food journalers skip logging foods "that may put them over a calorie goal". **[R]** (Cordeiro 2015)
- MacroFactor shows no red numbers and no over-target warnings: "nothing about MacroFactor will tell you that you're
  doing something bad if you don't adhere to your diet". **[R]**
  [MacroFactor, adherence-neutral](https://macrofactor.com/adherence-neutral/) (the page compares other apps' red
  numbers with its dashboard)
- These studies describe clinical or student samples and associations, not effects on all users.

**Recommendation [Rec]**

```
Under goal     1,450 of 2,000 kcal                 550 left
               ████████████████░░░░░░░│

Over goal      2,140 of 2,000 kcal                 140 over
               ██████████████████████│▓▓            ▓ = same hue, striped
```

- **A hand-drawn bar with a goal mark** (Compose `Canvas`), 8 dp thick for calories and 4–6 dp for macros.
- **Over goal:** the scale rescales so the goal mark moves left, and the part past the mark is the same hue with a
  stripe pattern. Text says "140 over" in the normal text colour. No red, no warning icon, no message.
- **Under goal gets no reward colour** either. Reaching a goal is shown by the bar meeting the mark, nothing more.
- **Number first, bar second.** The text carries the value; the bar is a glance aid. That also satisfies the rule
  that colour is not the only channel.
- **Each macro is its own labelled bar**, not a stacked bar and not nested rings.
- **Macro colours.** Start from ColorBrewer's three-class Dark2 set: protein `#7570B3`, fat `#D95F02`, carbs
  `#1B9E77`. **[R]** for the palette
  ([ColorBrewer](https://raw.githubusercontent.com/axismaps/colorbrewer/master/colorbrewer_schemes.js)). By our own
  calculation each is at least 3:1 against white (4.4, 3.8, 3.4) and against a dark surface `#141218` (4.2, 5.0,
  5.5), which is the WCAG threshold for graphics. Recheck against the final theme surfaces and with a
  colour-blindness simulator. An alternative that also
  passes on both is Okabe-Ito blue `#0072B2`, vermilion `#D55E00` and green `#009E73`
  ([Okabe and Ito](https://jfly.uni-koeln.de/color/)); vermilion reads as red to some, so we prefer Dark2.
- **Macro colours appear only next to the macro's name.** They are never the only way to tell the bars apart.
- **Coach views use the same neutral bars** for students. No red, yellow, green ranking of people's eating.
- **Charts library:** the bars and the weekly chart are simple enough to draw with `Canvas`. If a library is wanted
  later, KoalaPlot (MIT, all targets, has bullet graphs, but 0.x) and Vico (Apache-2.0, active) are the candidates.
  **[R]** [KoalaPlot](https://github.com/KoalaPlot/koalaplot-core),
  [Vico](https://github.com/patrykandpatrick/vico/releases)

### 4.4 Shape, motion and Material 3 Expressive

- Material 3 Expressive (May 2025) adds springy motion, emphasized type and shape morphing. **[R]**
  [Google blog](https://blog.google/products/android/material-3-expressive-android-wearos-launch/) Jetpack Compose
  material3 1.5.0 (18 Nov 2026) made most Expressive components stable; Compose Multiplatform 1.13.0 (1 Dec 2026)
  ships material3 1.13.0 based on it. Whether every Expressive API is stable in common code was not verified. **[R]**
  [material3 releases](https://developer.android.com/jetpack/androidx/releases/compose-material3),
  [CMP 1.13](https://kotlinlang.org/docs/multiplatform/whats-new-compose-113.html)
- `MotionScheme.standard()` is "for utilitarian UI elements and recurring interactions"; `expressive()` is for hero
  moments. **[R]**
  [MotionScheme source](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt)
- Wavy progress indicators exist, but "at very small sizes, the wavy shape might not be as visible". **[R]**

**Recommendation [Rec]:** standard motion scheme; default Material shapes; extended FAB; connected button group for
"dry / cooked" and "grams / percent". No wavy bars, no shape morphing, no celebration animations. Respect the system
"remove animations" setting; Compose follows the animator duration scale on Android, and Compose Multiplatform 1.13
fixed Reduce Motion on iOS. **[R]**
[CMP changelog](https://github.com/JetBrains/compose-multiplatform/blob/master/CHANGELOG.md)

### 4.5 Components

| Need | Component | Notes |
|---|---|---|
| Top-level navigation | `NavigationSuiteScaffold` | bar on phones, rail on tablets **[V]** |
| Add food | Full screen with a search bar | search bar is 56 dp high **[R]** |
| Amount, entry edit | Modal bottom sheet, `skipPartiallyExpanded` | sheets max 640 dp wide **[R]** |
| Recent / Frequent / Recipes / Meals | Secondary tabs | inside content **[R]** |
| Dry / cooked, grams / percent | Connected button group or segmented button | 2–5 options |
| Filters (students, groups) | Filter chips | 32 dp high **[R]** |
| Diary and student rows | List items | one-line 56 dp, two-line 72 dp, three-line 88 dp **[R]** |
| "Logged · Undo" | Snackbar with one action | one at a time; duration extends with accessibility timeouts **[R]** |
| Delete entry | Bin icon button on the row (48 dp), entry sheet item, multi-select action, TalkBack custom action | each with Undo, none with a question; no swipe to delete (3.1) |
| Plan editor, recipe builder | Full screen | Compose has no full-screen dialog component **[R]** |
| Date | Week strip plus modal date picker | |
| Confirm destructive action | Basic dialog | |

Sizes are from the androidx token sources and
[Compose component docs](https://developer.android.com/develop/ui/compose/components). Predictive back is on by
default for apps targeting API 36, and sheets and the search bar animate with it. **[R]**
[Predictive back](https://developer.android.com/develop/ui/compose/system/predictive-back-setup)

---

## 5. Onboarding, states, accessibility, localization

### 5.1 Onboarding

**Evidence**

- NN/g: "avoid creating app onboarding whenever possible"; tutorials "didn't improve task performance"; prefer help
  in context. **[R]** [Mobile-app onboarding, 2020](https://www.nngroup.com/articles/mobile-app-onboarding/),
  [tutorials, 2023](https://www.nngroup.com/articles/onboarding-tutorials/)
- Login walls: users are "utterly vexed to have to enter information before they get a taste". **[R]**
  [NN/g login walls](https://www.nngroup.com/articles/login-walls/)
- The category does the opposite. Health and fitness apps average about 36 onboarding screens (MyFitnessPal 38,
  Yazio 47, Noom about 100), and 46 % put a paywall in onboarding. **[R]**
  [Mobbin study of 1,460 flows, 2026](https://mobbin.com/blog/the-long-onboarding-a-study-of-1-460-flows)
  Screenshot references: [Noom funnel walkthrough](https://www.revenuecat.com/blog/growth/web-to-app-onboarding-funnel),
  [Cal AI onboarding](https://screensdesign.com/showcase/cal-ai-calorie-tracker).
- Abandonment happens mostly before the first log (section 1.1), and users with an explicit plan stayed far more
  often (14.3 % against 4.0 % active). **[R]** ("The Eatery" study, above)

**Recommendation [Rec]: one screen, then the first log.**

Revision 1 ended onboarding on an empty diary. The evidence above says the first log is where most people are lost,
so the first run now has one job: get a first entry saved, then offer a goal.

**Step 1: Welcome**

```
┌───────────────────────────────────────────┐
│ Track what you eat, including what you    │
│ cook yourself.                            │
│                                           │
│ • No account. Your diary stays on this    │
│   phone and in your phone's own backup.   │
│ • Free, with no ads.                      │
│                                           │
│ Language  [ English ▾ ]   Units [ g ▾ ]   │
│                                           │
│              [ Start ]                    │
└───────────────────────────────────────────┘
```

**Step 2: the diary with a first-log card** (in place of the summary, until the first entry exists)

```
┌───────────────────────────────────────────┐
│ ‹  Sat, Dec 5  ›      [scan]  [⋮]         │
├───────────────────────────────────────────┤
│ What did you eat last?                    │
│ [🔍 Search foods…                      ]  │  tap opens Add food, keyboard up
│ [ Scan a barcode ]   [ Just the calories ]│  scanner · quick add
│ Cooked it yourself? Weigh dry or cooked,  │
│ we handle the difference.                 │
├───────────────────────────────────────────┤
│ Breakfast · Lunch · Dinner · Snack        │
│                              [ + Add food]│
└───────────────────────────────────────────┘
```

**Step 3: right after the first entry is saved**, the "Logged · Undo" snackbar shows and a card replaces the
first-log card:

```
│ Logged: Oatmeal, dry · 60 g · 228 kcal          │
│ Want a daily calorie goal?                      │
│ [ kcal per day ]      [ Skip ]  [ Save goal ]   │  field empty, hint text only
│ Macros and details: More → Goals                │
```

- **The first-log card asks about the last thing eaten**, a question everyone can answer at any hour. All three
  routes (search, scan, quick add) reach a saved entry inside the P0 budgets.
- **The goal is optional and comes after the first log**, not before it. It is one field, kcal only; the field shows
  a hint, never a pre-filled number, because the app has no body data to suggest one (3.6). "Skip" removes the card;
  the summary then keeps its "Set a goal" line (3.1).
- **Key metric: time to first log**, from the first app start to the first saved entry, and the share of new users
  who save one on day one. The app sends no analytics, so this is measured in moderated usability sessions and a
  closed beta, by stopwatch or screen recording with consent. Target for a tester who knows what they ate: under
  60 seconds at the median. Revisit the target after the first sessions.
- On Welcome, language and units default from the device and can be changed there.
- No goal quiz, no permissions, no sign-up before the first log.
- First-use hints appear where they apply: the dry/cooked switch the first time a paired food is opened; the pot
  step the first time a recipe is built; the server-lookup note on the first scan.
- Permissions are asked in context: camera on first scan, notifications when the user turns on a reminder. Android
  13 and later have notifications off by default and recommend asking from a user action. **[R]**
  [Notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- "Restore from a backup" is a text link under Start (P0, because automatic backup is P0). After a reinstall where
  Android restored the data itself, the welcome screen is skipped.

### 5.2 Empty states

NN/g gives an empty state three jobs: say what the status is, teach what goes here, and give a direct way to start.
**[R]** [NN/g empty states](https://www.nngroup.com/articles/empty-state-interface-design/)

| Screen | Text | Action |
|---|---|---|
| Diary, before the first entry ever | First-log card (5.1): "What did you eat last?" | Search · Scan a barcode · Just the calories |
| Diary, an empty today later on | "Nothing logged yet today." | Add food · Scan a barcode |
| Diary, a past empty day | "Nothing logged on this day." | Add food · Copy a day here |
| Recent / Frequent | "Foods you log will show up here for one-tap repeat." | (search field focused, keyboard up) |
| Recipes | "Cook a pot once, log portions all week. We do the maths from the pot's weight." | New recipe |
| Saved meals | "Save a meal from your diary to log it again in one tap." | — |
| Templates | "A template is a whole day of food that you can put into the diary again, on one day or on many. Open a day in the Diary and choose “Save day as template” in its menu." | — |
| Cookware | "Add a pot with its empty weight, so you never subtract it yourself." | Add a pot |
| My yields | "When you weigh a food dry and cooked, your own factor appears here." | — |
| Report | "Log for a day or two and your week will appear here." | — |
| Students | "No students yet. Invite your first student with a QR code or a link." | Invite |
| Templates | "Save any plan as a template to reuse it." | — |
| Search, no results | "Nothing found for 'tvorog'." + nearest spellings | Scan · Add from label · Quick add |

### 5.3 Errors and offline

NN/g: do not rely on colour alone, take a positive tone, do not blame the user, let them fix the original input, and
offer a remedy. **[R]** [NN/g error messages, 2023](https://www.nngroup.com/articles/error-message-guidelines/)

**Offline is the normal state of this app.** Do not show an "offline" banner on the diary: nothing there needs the
network. Show connectivity only where it matters.

| Situation | What the user sees |
|---|---|
| Barcode lookup with no network | "Couldn't reach the server. You can add this product from its label now, or try again later." |
| A lookup our server can't answer because it is not there, and the database that could is not on the phone (S5-02) | A sheet over the result: "Our server can't be reached", the databases with their sizes, "Wi-Fi only", **Not now** and **Download**. Nothing is ticked beforehand. After "Download" the same lookup runs again by itself. The sheet comes up by itself at most once in 14 days and 3 times in all; after that only the line "Download databases to search without internet" under the result |
| The same lookup after "Not now", or with nothing to offer (S5-02) | It goes to Open Food Facts from the phone. The first time one quiet line, not a dialog: "Our server is unavailable, so this lookup went directly to Open Food Facts. They see your IP address and what you looked up." The food sheet names the source "Open Food Facts (direct)". Search lists such results in a group of their own under the foods of the phone, and asks only when the typing has rested or Search is pressed |
| Open Food Facts can't be reached either (S5-02) | The end of the road, with every way on: "We couldn't reach our server or Open Food Facts." and **Add from label**, **Quick add**, **Try again**. In search the sentence replaces "Nothing found", with Scan a barcode (the way to the label form), Quick add and Try again |
| Too many direct lookups in a minute (S5-02) | "Too many lookups in a minute for Open Food Facts. Try again in a minute." Nothing is sent meanwhile |
| Offline-only mode | "The app is offline-only. Add this product from its label, or switch to online search in Food databases." No sheet, no direct lookup: no network at all |
| The server needs a newer app (S5-01) | A card "Please update the app" with "Open the store page", also on the diary: unlike a missing connection it does not pass by itself. The search says "Please update the app to search online — showing foods on this phone" |
| Plan sent while offline | "Will be sent when you're online." on the plan; it sends without further action |
| Student's data is old | "Last update received Dec 4, 21:10." |
| Invite link opened without network | "Connect to the internet to accept this invite. Nothing has been shared yet." |
| Amount is not a number | Inline under the field: "Enter a number, for example 150." |
| Cooked weight not above the pot's weight | Inline, with the pot's tare (see 3.5) |
| Label values do not add up | Inline warning that does not block saving (see 3.4) |
| Unknown nutrient | "–" in place of the number; the day total says "at least" |
| Restore failed | "This file couldn't be read. It may be damaged or from a newer version." Nothing is changed. |
| Off-phone backup copy failed | On the More row and in Backup: "Couldn't save the copy to the chosen folder. Your diary is safe on this phone." with Fix. No pop-up. |
| Recovery phrase wrong | "That doesn't match. Check each word." The entered words stay. |
| Recipient revoked access | "Anna stopped sharing on Dec 5. Her data has been removed from this phone." |

Google's offline guidance: pair any icon with text, queue actions, and "be clear about where the data is stored and
who has access to it". **[R]** [web.dev offline UX](https://web.dev/articles/offline-ux-design-guidelines),
[Google Design](https://design.google/library/offline-design)

**Crashes.** There is no crash SDK. After a crash the next start offers "Something went wrong last time. See the
report?", which opens the full text with Copy, Save and Share. Nothing is sent by the app. Models: NewPipe ("JSON is
a text-based format, allowing users to read the data and check exactly what data could be sent") and AntennaPod's
"Report bug" screen with Copy and Export. **[R]** [NewPipe privacy](https://newpipe.net/legal/privacy/),
[AntennaPod](https://antennapod.org/documentation/bugs-first-aid/bug-report)

### 5.4 Reminders

- Off by default; times chosen by the user; "skip if I already logged this meal".
- A push made app use in the next 24 hours 3.9 % more likely in one trial; the effect is small. **[R]**
  [Bidargaddi et al., 2018](https://mhealth.jmir.org/2018/11/e10123/)
- Researchers advise against "nagging notifications pointing out a lack of tracking" and suggest "reducing logging
  reminders and encouraging breaks". **[R]** (Epstein 2016, Eikey 2021)
- Exact alarms are denied by default on Android 14; Google says to use inexact alarms for this kind of reminder.
  `setWindow()` has a 10-minute minimum window, and alarms must be re-registered after a reboot. **[R]**
  [Exact alarms](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms),
  [Scheduling alarms](https://developer.android.com/develop/background-work/services/alarms/schedule) The settings
  screen should say "around 13:00".
- Reminder text is neutral: "Lunch?" Never "You haven't logged today."
- No re-engagement notifications after a gap. When someone returns after days away, the diary opens on today with no
  comment.

### 5.5 Accessibility

| Requirement | Number | Source |
|---|---|---|
| Touch target | 48 × 48 dp, 8 dp apart | **[R]** [Compose accessibility defaults](https://developer.android.com/develop/ui/compose/accessibility/api-defaults) |
| Minimum target (WCAG 2.2 AA) | 24 × 24 CSS px | **[R]** [SC 2.5.8](https://www.w3.org/WAI/WCAG22/Understanding/target-size-minimum.html) |
| Text contrast (AA) | 4.5:1; 3:1 for large text | **[R]** [SC 1.4.3](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html) |
| Graphics and control states (AA) | 3:1 against adjacent colours | **[V]** [SC 1.4.11](https://w3.org/WAI/WCAG22/Understanding/non-text-contrast) |
| Colour not the only channel (A) | — | **[R]** [SC 1.4.1](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html) |
| Dragging has a single-pointer alternative (AA) | — | **[R]** [SC 2.5.7](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html) |
| Text scales to 200 % | Android 14 non-linear scaling | **[R]** [Android 14 features](https://developer.android.com/about/versions/14/features) |

**Applied to this app [Rec]**

- **Per-row "+" and "✎" buttons get a 48 dp touch area** even where the icon is 24 dp.
- **Every swipe and long-press has a visible alternative** (row menu) and a TalkBack custom action. Compose documents
  custom actions for "swipe to dismiss or drag and drop". **[R]**
  [Compose semantics](https://developer.android.com/develop/ui/compose/accessibility/semantics)
- **Custom bars expose progress semantics** and a full-word description: "Protein, 92 of 140 grams". A hand-drawn
  chart has no semantics unless they are added. **[R]** (same page)
- **The weekly chart has a text equivalent**: each bar is focusable ("Tuesday, 1,870 kilocalories, goal 2,000") and
  the summary below repeats the key numbers.
- **Rows are merged for screen readers**: "Oatmeal, dry, 60 grams, 228 kilocalories, breakfast".
- **Units are spoken as words.** How TalkBack reads "g", "ккал" or "Б/Ж/У" was not found in any source and must be
  tested on a device; until then, build descriptions from full words with plural forms.
- **At 200 % font size in Russian** (the worst case) the macro lines wrap to two lines; nothing is clipped. No fixed
  heights on text containers; do not use sp for padding. **[R]** (Android 14 features)
- **Test with** `@PreviewFontScales`, `@PreviewLightDark` and Compose accessibility checks. **[R]**
  [Compose previews](https://developer.android.com/develop/ui/compose/tooling/previews)
- **iOS later:** Compose Multiplatform maps semantics to VoiceOver and, from 1.13, follows Dynamic Type. **[R]**
  Support for custom actions on iOS was not verified.

### 5.6 Localization (EN and RU)

**Plurals**

- Russian has four categories: one (1, 21, 31), few (2–4, 22–24), many (0, 5–20, 25–30), other (all fractions). **[R]**
  [CLDR plural rules](https://www.unicode.org/cldr/charts/latest/supplemental/language_plural_rules.html)
- Every decimal, including "1,0", takes "other", which in Russian needs the genitive singular: "1,5 грамма",
  "0,5 порции". The CLDR rule is sourced; the word forms are our application of it. **[Rec]**
- Compose Multiplatform plural resources support all the categories. Placeholders are only `%1$s` and `%1$d`; there
  is no number formatting in resources and no ICU MessageFormat. **[V]**
  [CMP resources](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html)
- Where plurals are awkward, use quantity-neutral wording: "Продуктов: 12", "Порций: 1,5". Both JetBrains and
  Microsoft's Russian style guide recommend this. **[R]**
  [Microsoft Russian Style Guide](https://download.microsoft.com/download/c/8/a/c8ab1532-a15d-4f94-96c2-9740bc230757/rus-rus-StyleGuide.pdf)
- Units as symbols avoid plurals entirely: "150 г", "250 ккал".

**Numbers and units**

| | en-US | ru-RU | Source |
|---|---|---|---|
| Decimal separator | `.` | `,` | **[R]** [CLDR ru numbers](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-numbers-full/main/ru/numbers.json) |
| Thousands | `,` | no-break space | **[R]** |
| Number and unit | "150 g" with a no-break space | "150 г" with a no-break space, no full stop | **[R]** [Google style](https://developers.google.com/style/units-of-measure), [GOST 8.417](https://ru.wikisource.org/wiki/ГОСТ_8.417) |
| Energy | kcal ("Calories" on US labels) | ккал | **[R]** |
| Macros, long | Protein, Fat, Carbs | Белки, Жиры, Углеводы | **[R]** (TR TS 022/2011 order) |
| Macros, short | P / F / C | Б / Ж / У | store listings only **[S]** |
| Time | 1:05 PM | 13:05 | **[R]** [CLDR time data](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-core/supplemental/timeData.json) |
| Short date | Dec 5 | 5 дек. | **[R]** CLDR |
| Month in a date | December 5 | 5 декабря (genitive) | **[R]** CLDR |
| Month as a header | December 2026 | Декабрь 2026 (nominative) | **[R]** CLDR |
| Weekdays, short | Sun … Sat | вс, пн, вт, ср, чт, пт, сб | **[R]** CLDR |
| Week starts | Sunday | Monday | **[R]** CLDR week data |

- **Input accepts both "," and "."** in any language.
- **There is no common number or date formatting API** in Compose Multiplatform, and kotlinx-datetime has no locale
  support. Formatting goes through a small platform layer. **[R]**
  [CMP regional formats](https://kotlinlang.org/docs/multiplatform/compose-regional-format.html),
  [kotlinx-datetime](https://github.com/Kotlin/kotlinx-datetime/blob/master/README.md)
- **Macro order differs by language**: P/F/C order in English follows common app practice; Russian users expect
  Б/Ж/У. Keep one order per language everywhere, including the label form.
- **Ounces:** a US label ounce is 28 g and a fluid ounce 30 mL, while the exact values are 28.35 g and 29.57 mL.
  **[R]** [FDA metric equivalents](https://www.fda.gov/regulatory-information/search-fda-guidance-documents/guidance-industry-guidelines-determining-metric-equivalents-household-measures)
  Convert with the exact value and expect small differences from labels.
- **kJ** is not needed for the US. EAEU and EU labels carry both kJ and kcal; the label form reads kcal. **[R]**

**Text length and layout**

- Short strings grow the most in translation: IBM's figures give 200–300 % for strings up to 10 characters and
  180–200 % for 11–20. These are for European languages in general, not Russian specifically. **[R]**
  [W3C, text size in translation](https://www.w3.org/International/articles/article-text-size)
- No fixed widths on buttons, chips or tabs; allow two lines on list rows; never abbreviate just to fit. **[R]** (W3C)
- Tabs with four labels (Recent, Frequent, Recipes, Meals → Недавние, Частые, Рецепты, Наборы) must scroll when they
  do not fit.
- Android's `en-XA` pseudolocale tests expansion for Android resources. **[R]**
  [Pseudolocales](https://developer.android.com/guide/topics/resources/pseudolocales) It probably does not apply to
  Compose Multiplatform resources (our inference), so add a debug build setting that pads strings instead.

**Language switching**

- Android 13 and later offer per-app language in system settings, declared through `localeConfig`. **[R]**
  [Per-app language](https://developer.android.com/guide/topics/resources/app-languages)
- Compose Multiplatform has no common locale API yet; the documented workaround is an `expect`/`actual` entry point.
  **[R]** [CMP resource environment](https://kotlinlang.org/docs/multiplatform/compose-resource-environment.html)
- On iOS, Apple recommends sending users to system Settings to change an app's language. **[R]**
  [WWDC 2019, session 403](https://developer.apple.com/videos/play/wwdc2019/403/)
- **Recommendation [Rec]:** the in-app setting offers System, English, Русский, and also registers with Android's
  per-app language. Food search always matches both languages whatever the UI language, as the domain does now.

**Russian wording [Rec, from the cited style guides]**

- «вы» in lower case; sentence case for titles and buttons. **[R]** (Microsoft guide; Kontur guide)
- Buttons as infinitives: «Сохранить», «Добавить», «Записать». This matches Microsoft's own examples; no guide we
  read states it as a rule.
- No gendered past tense about the user: «Съедено», «Добавлено», «Цель достигнута», not «Вы съели». Microsoft:
  "Avoid using the masculine or feminine gender when referring to the user." **[R]**
- No exclamation marks in errors; «Не удалось…» for failures. **[R]** (Microsoft guide)
- Quotation marks «»; a spaced em dash; no full stop at the end of a label or hint. **[R]**
- Fold «ё» to «е» in search on both sides. **[R]** [Snowball Russian stemmer](https://snowballstem.org/algorithms/russian/stemmer.html)

**English wording [Rec]**

- Sentence case, second person, numerals, no blame. **[R]**
  [Material communication codelab](https://codelabs.developers.google.com/codelabs/material-communication-guidance)
- Neutral words for food and amounts: "over", "left", "logged". Not "cheat", "bad", "guilty", "burn off", "earned".
  Google's inclusive-language guide warns against words that "introduce an opinion". **[R]**
  [Google developer style](https://developers.google.com/style/inclusive-documentation)

---

## 6. Privacy UX

### 6.1 What the research says

- **A plain sentence is enough.** In five studies with 683 participants, "simple text disclosures that messages are
  'encrypted' are sufficient"; icons had a negative effect; reputation mattered more than visuals. **[R]**
  [Stransky et al., SOUPS 2021](https://www.usenix.org/system/files/soups2021-stransky.pdf)
- **Short messages can oversell.** Users noticed in-app encryption messages but did not attend to them, and brief
  ones overstated what encryption protects (metadata was the gap). **[R]**
  [Akgul et al., USENIX Security 2021](https://www.usenix.org/system/files/sec21-akgul.pdf)
- **Many users doubt encryption works**: three quarters of 125 respondents believed encrypted messages could be read
  by others. **[R]** [Abu-Salma et al., 2018](https://www.usenix.org/conference/foci18/presentation/abu-salma)
- **Store privacy labels do not reach people.** Most of 24 iPhone users had never noticed them, all misread at least
  one term, and many wanted controls next to the disclosure. **[R]**
  [Zhang et al., PoPETs 2022](https://www.petsymposium.org/popets/2022/popets-2022-0106.pdf)
- **Explain at the moment it matters.** Just-in-time notices suit "data practices considered sensitive or
  unexpected". **[R]** [Schaub et al., SOUPS 2015](https://www.usenix.org/system/files/conference/soups2015/soups15-paper-schaub.pdf)
- **Recovery credentials are misunderstood.** 44 % of Signal users surveyed could not explain what the PIN was for;
  the authors recommend a name that states the purpose. **[R]**
  [Bailey et al., SOUPS 2021](https://usenix.org/system/files/soups2021-bailey.pdf) At an encrypted email provider,
  recovery codes were valued but hard to use, and problems came from "not understanding the underlying security
  implications". **[R]** [Höltervennhoff et al., USENIX Security 2024](https://www.usenix.org/conference/usenixsecurity24/presentation/h%C3%B6ltervennhoff)
- **Make users prove they saved the phrase**: wallets "should enforce seed phrase back-ups by asking the users to
  input a certain number of words". **[R]** [Mai et al., SOUPS 2020](https://www.usenix.org/system/files/soups2020-mai.pdf)
- No study was found on whether "stored only on this device" wording raises trust.

### 6.2 How to say "local-first"

**Wording used by comparable apps [R]**

| App | Wording | Source |
|---|---|---|
| Obsidian | "All data is saved locally on your device and is never sent to our servers." Then it names its one network call and where to turn it off. | [Privacy](https://obsidian.md/privacy) |
| Obsidian Sync | "We can't read your data." "We're not able to recover your password, or any encrypted data for you." | [Sync security](https://obsidian.md/help/sync/security) |
| OpenNutriTracker | "No account, no sign-in, no analytics, no ads." | [README](https://github.com/simonoppowa/OpenNutriTracker) |
| Waistline | "the only information sent to Open Food Facts or the USDA is the product barcode" | [README](https://raw.githubusercontent.com/davidhealey/waistline/master/README.md) |
| Organic Maps | A list: "No ads", "No tracking", "No data collection", "No phoning home", plus a link to an independent tracker scan. | [organicmaps.app](https://organicmaps.app/) |
| 1Password | "This keeps your data safe from intruders, but it also means that no one can reset your password." | [Support](https://support.1password.com/forgot-account-password/) |

**Principles [Rec]**

1. **Say what is true now, in the user's words.** "Your diary stays on this phone." Not "local-first", not
   "zero-knowledge". With Android Auto Backup on (6.5), the true sentence names it: "…and in your phone's own
   backup".
2. **Name every network call, with its switch beside it.** There is one by default. Obsidian's pattern (statement,
   the exception, where to turn it off) fits exactly.
3. **Show state, not promises.** The More screen row reads "Everything stays on this phone" or "Sharing daily totals
   with Maria". The Privacy screen lists what is on.
4. **Put the proof one tap away**: the source code and the privacy policy. An in-app log of every outgoing request
   is our own idea; no comparable app was found doing it, so it is P3 (3.12).
5. **Do not oversell.** When sync or coach features are on, say what the server does see. A short version on the
   screen and the full table from the product document behind "Details".
6. **Pair each benefit with its cost**, as 1Password does: "Only your phones can read this. That also means we can't
   restore it for you."
7. **Controls live where the explanation is.** The online search switch (offline-only mode) is in Food databases
   next to its description, and the Privacy screen points to it.

**The barcode disclosure** appears inside the scanner on first use (3.4), not only in settings. Google Play's
prominent-disclosure rules, where they apply, require the notice "within the app itself" and "in the normal usage of
the app", not behind a menu. **[R]**
[Google Play user data policy](https://support.google.com/googleplay/android-developer/answer/10144311) Whether a
bare barcode counts as personal data under that policy is a question for the store submission, not settled here.

### 6.3 Turning on the server (coach mode, accepting an invite, device sync)

Each of these is the first time the app contacts our server. One confirmation screen serves coach mode and device
sync. **Accepting an invite does not show it as a separate step**: the invite screen (3.11) carries the same
disclosure in short form with a link to the full one, so the student consents once. The screen for coach mode:

```
┌───────────────────────────────────────────────────────┐
│ Turn on coach features                                │
│                                                       │
│ Until now this app has not contacted our server.      │
│ Coach features need it to pass encrypted messages     │
│ between phones.                                       │
│                                                       │
│ Our server will see                                   │
│  • a random ID for this phone (no name, no email)     │
│  • when messages are sent, to which ID, and their size│
│  • your IP address while connected (not stored)       │
│ Our server cannot see                                 │
│  • what you eat, your recipes, plans or names         │
│                                                       │
│ You can turn this off at any time. Turning it off     │
│ deletes this phone's ID and waiting messages from     │
│ the server.                        [ Details ]        │
│                                                       │
│        [ Not now ]              [ Turn on ]           │
└───────────────────────────────────────────────────────┘
```

- Equal-weight buttons; nothing pre-ticked; leaving the screen is not consent. Google Play's consent rules require
  "affirmative user action" and forbid treating navigation away as consent. **[R]** (Google Play policy above)
  Washington's My Health My Data Act excludes consent obtained through "deceptive designs" or by accepting broad
  terms. **[R]** [RCW 19.373](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373&full=true)
- **What comes after turning on depends on the role (6.5).** Coach mode goes straight to the recovery phrase, and
  coach features stay off until it is confirmed. Accepting an invite and device sync do not ask for it then.
- **Device sync has its own words in the same screen (S5-01):** "Turn on sync", what the installation ID is for between a
  person's own phones, and that stopping deletes the ID unless coach features still need it. It is shown on either phone as
  long as no phone is linked.

### 6.4 Sharing with a coach

The consent screen is in 3.11. The rules behind it:

- **Granular, with the least as the default.** Apple Health Sharing: "granular control over which data types they
  choose to share and with whom". **[R]**
  [Apple, 2021](https://www.apple.com/newsroom/2021/06/apple-advances-personal-health-by-introducing-secure-sharing-and-new-insights/)
- **Preview before sharing.**
- **Revocation is as easy as granting and in the same place.** GDPR Article 7(3), for later EU use: "It shall be as
  easy to withdraw as to give consent." **[R]** [GDPR Art. 7](https://gdpr-info.eu/art-7-gdpr/)
- **Say what stopping does and does not do.** Google Fit separates disconnecting from deleting. **[R]**
  [Google Fit](https://support.google.com/fit/answer/6098255) Ours: "Sharing stops now. Maria's app deletes what it
  has when it next connects. We can't remove anything she copied elsewhere."
- **Tell the student what the coach is.** "Maria receives this on her own phone. What she does with it is up to her."
  This is a product-document requirement.
- **The coach sees the access level everywhere** (3.8, 3.9), so a missing tab is explained, not mysterious.
- **Patterns to avoid**, named in the FTC report and the EDPB guidelines **[R]**: preselected broad sharing;
  confirm-shaming on "Not now"; a brighter Accept button; repeated prompts to share more; more steps to revoke than
  to grant; a dead end after revoking.
- **A coach must not be able to nag for more access from the app.** If "ask for full diary" exists, it sends one
  request that the student can dismiss for good.

### 6.5 Keys, recovery phrase, devices

**What comparable apps do [R]**

| Topic | Practice | Source |
|---|---|---|
| Length | 12 words (Proton, Anytype), 24 words (Ente), 64 characters (Signal backups) | [Proton](https://proton.me/support/recovery-phrase), [Anytype](https://doc.anytype.io/anytype-docs/getting-started/vault-and-key), [Signal](https://signal.org/blog/introducing-secure-backups/) |
| Word list | BIP-39 words are identifiable by their first four letters, which allows autocomplete on entry | [BIP-39](https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki) |
| Confirmation | Signal asks the user to "Enter the recovery key that you just recorded", with "See key again" | Signal Android strings |
| Saving | Copy, save to a password manager, download a PDF (Proton), printable kit (1Password) | [1Password Emergency Kit](https://support.1password.com/emergency-kit/) |
| Warning | "If you lose it, you won't be able to recover your account." | Signal Android strings |
| Reminders | Signal: "We'll occasionally ask you to verify your key", with "Not now". Aegis: frequency set by the user. | Signal and Aegis strings |
| Device linking | New device shows a QR; the existing phone unlocks, then scans it; the user chooses whether to transfer history | [Signal, 2025](https://signal.org/blog/a-synchronized-start-for-linked-devices/) |
| Device list | Named devices with "last active"; remove with one tap; auto-unlink after inactivity (WhatsApp: 30 days) | [WhatsApp](https://faq.whatsapp.com/378279804439436) |
| Risk | Malicious QR codes that link a victim's account to an attacker's device are a known attack | **[S]** MITRE ATT&CK T1676 |

Screenshot references:
[Signal linking screens](https://signal.org/blog/images/synchronized-start-header.png) (the transfer choice);
[Signal backups opt-in](https://signal.org/blog/images/backups-header.png);
[Cryptomator recovery key dialogs](https://docs.cryptomator.org/desktop/password-and-recovery-key/).

**Recommendation [Rec]**

- **Call it the "recovery phrase"** and say what it is for on the screen that shows it: "These 12 words restore your
  keys on a new phone. Without them, and without a second device, your coach connection and synced data can't be
  restored. We can't reset them."
- **Who must save it (Revision 2):**

| Role | Recovery phrase | Why |
|---|---|---|
| Regular user, no server | Not shown | There are no keys to lose. The diary is protected by backup. |
| Student | Optional, deferred | Losing it costs one re-invite, which the coach does in one tap. Offered once, as a dismissible card, a week after the first plan arrives, and always in More → Backup. Never during the invite. |
| Device sync on | Optional, offered at linking | The second device is itself a copy of the keys. |
| Coach | Required | Without it, a lost phone breaks every student connection at once (see "When a phone is lost"). Coach features stay off until the phrase is confirmed. |
- **Flow:** show the words → offer Copy and Save as file → ask for three of the words back → done. "See the words
  again" is always available. Word count and format must follow the cryptographic design; 12 BIP-39-style words is
  an assumption.
- **Re-check occasionally**, snoozable, with the reason stated, and a setting to turn it off.
- **Link a device** with the Signal pattern: the new device shows the code; the existing phone asks for the screen
  lock, scans, then names the device. Copy on the scanner: "Only scan a code shown on your own device."
- **Devices list** with name, added date, last active, and Remove.
- **Backup state without nagging:** the More row shows where the backup is and when it last ran. A passive bar
  appears in Backup only when the off-phone copy is older than the latest changes, as in Aegis. **[R]** No pop-ups.

**Automatic backup (P0, Revision 2)**

Without an account, "I lost everything" is the main way this design can fail a user, so automatic backup moved from
a manual P1 feature to P0. **[Rec]**

What Android offers out of the box **[R]**
([Auto Backup](https://developer.android.com/identity/data/autobackup)):

- Apps targeting API 23 or higher take part in Auto Backup by default (`android:allowBackup` defaults to true).
- Data goes to "a private folder in the user's Google Drive account, limited to 25 MB per app", and does not count
  toward the user's Drive quota.
- It runs roughly once a day, when backup is enabled on the device, the device is idle and on Wi-Fi.
- "The backup is end-to-end encrypted on devices running Android 9 or higher using the device's PIN, pattern, or
  password", which requires a screen lock to be set.

Recommendation **[Rec]**:

1. **Local snapshots, always on.** One encrypted snapshot a day in app storage, keeping the last 7. Covers bad
   updates, corruption and mistaken deletes. Says on screen that it does not survive a lost phone.
2. **Android Auto Backup stays on.** It is the only off-phone copy that needs no setup and restores on reinstall
   without the user doing anything (U18). Because it does take data off the phone, the welcome text and the Privacy
   screen must say so plainly: "Android may back up this app to your Google account, end-to-end encrypted with your
   screen lock. You can turn this off in your phone's settings." Size limit: the diary must stay under 25 MB in
   that backup, or the backup silently stops; exclude caches and the food database, which is reinstalled with the
   app.
3. **"Copy off this phone" to a place the user picks**, offered once after the third day with entries: a folder
   picked through the system file picker (which can be a cloud drive or a computer share), written after changes,
   at most daily. Options: "A folder I choose" · "Not now". The choice and its last run show in Backup, on the More
   row and in Privacy.
4. **Restore:** "Restore from a backup" on Welcome and in Backup; restoring shows the backup's date and entry count
   before replacing anything.

Open: whether the folder copy is encrypted, and with what key. Encrypting it needs a secret the user keeps (a backup
password or the recovery phrase), which brings back the friction this section removes for regular users (section 9).

**When a phone is lost [Rec]**

| Who | What the phone held | With backup and phrase | With backup, no phrase | With nothing |
|---|---|---|---|---|
| Regular user | Diary, recipes, cookware, yields, goals, settings | — | Everything returns from the backup | Data is gone. The Backup screen said so in advance. |
| Student | The above, plus the coach connection and received plans | Everything returns; the connection resumes | Diary and plans return; the coach taps "Invite again" and the student accepts (S1) | Starts over; coach re-invites |
| Coach | Own diary; student list, plans, templates, drafts, coach keys; copies of students' shared data | Own data, plans, templates and the student list return. Keys return from the phrase, so every connection resumes. Students' shared data is re-sent by their phones within each one's access level as they connect; nothing is asked of students | Plans and templates return, but every connection is broken: each student must accept a new invite. The invite says it is a new connection, and the student is told to confirm with the coach outside the app before accepting, since the app cannot prove it is the same person | Starts over: no plans, no templates, every student re-invited |

- **Students' diaries are not in the coach's backup.** They are the students' data, shared under an access level the
  student can revoke; they come back from the students' phones, not from the coach's cloud. The coach's backup holds
  the coach's own work: plans, templates, the student list and keys protected by the phrase.
- This table is why the phrase is required for coaches only: the coach's loss multiplies across 30 students, a
  student's loss costs one re-invite.

### 6.6 Store declarations that touch the UI

- The Data safety form is mandatory even with no collection; data processed only on the device, and data that leaves
  the device but is unreadable by the developer, need not be declared as collected. **[R]**
  [Google Play Data safety](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en)
- Apple's definition of "collect" does not mention end-to-end encryption, so the iOS label needs its own check.
  **[R]** [Apple app privacy details](https://developer.apple.com/app-store/app-privacy-details/)
- Health apps on Google Play need a declaration, an in-app privacy policy link, and for non-medical apps a note that
  the app "is not a medical device". **[R]**
  [Google Play health apps policy](https://support.google.com/googleplay/android-developer/answer/16679511) Put the
  policy link and that sentence on About.
- Google Play's account-deletion rule is triggered by creating an account in the app; whether a key-pair identity on
  the mailbox counts is not stated. **[R]**
  [Account deletion](https://support.google.com/googleplay/android-developer/answer/13327111) Turning a feature off
  already deletes the server-side identity; label that control so it reads as deletion: "Turn off and delete my ID
  from the server".

---

## 7. Common mistakes in this category

| # | Mistake | Evidence | What we do instead |
|---|---|---|---|
| 1 | **Paywalling the basics.** | MyFitnessPal moved the barcode scanner to Premium on 1 Oct 2022 **[R]** ([Droid Life](https://www.droid-life.com/2022/08/24/myfitnesspal-puts-barcode-scanner-behind-premium-paywall/)); barcode, custom macros and ad-free logging are on its Premium list today **[R]** ([pricing](https://www.myfitnesspal.com/premium-plus)). In 72,084 reviews of 15 diet apps, "App charges" was the lowest-rated topic. **[R]** ([Zečević et al., 2021](https://pmc.ncbi.nlm.nih.gov/articles/PMC8103297/)) | Everything is free. Say so once, on the welcome screen and on About. |
| 2 | **Long onboarding with a wall at the end.** | About 36 screens on average in the category; 46 % paywall during onboarding. **[R]** (Mobbin 2026) | One screen, then the first log; goal after it (5.1). |
| 3 | **Forced accounts.** | NN/g on login walls. **[R]** | No account exists. |
| 4 | **Slow logging.** | 84 % called it tedious; logins collapsed after month 1. **[R]** (Laing 2014) | Action budgets in 1.3; stay in search; one-tap repeat. |
| 5 | **Unsorted or weak recents.** | Tedious after 50 foods. **[V]** (MyNetDiary test) | Recent and Frequent first, with last amounts. |
| 6 | **Homemade food is hard to log.** | Ease 4.6 of 7 against 6.5 for packaged. **[R]** (Cordeiro 2015) | Pot-weight recipes and dry/cooked factors are first-class. |
| 7 | **Raw or cooked chosen wrongly.** | Apps tell users to search for the word. **[R]** (Lifesum) | State chip on every result; explicit "I weighed it" switch. |
| 8 | **Duplicate and wrong database entries.** | Generic foods in MyFitnessPal "often have multiple entries … with highly variable nutritional information". **[R]** ([JMIR validation study, 2020](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7641788/)) Users know crowd data is unreliable. **[R]** (Cordeiro 2015) | Generic foods from USDA only, de-duplicated by the ranker; source label on each food; branded data only by barcode or brand word. |
| 9 | **Showing 0 for unknown.** | Sodium and cholesterol were underestimated because values were missing. **[R]** (same 2020 study) | "–" for unknown; "at least" on totals. |
| 10 | **Red numbers, green rewards.** | Eikey 2021; MacroFactor's adherence-neutral design. **[R]** | Neutral bars and text (4.3). |
| 11 | **End-of-day verdicts and projections.** | "If every day were like today…" was read as motivation to restrict. **[R]** (Eikey 2021) | No day verdict, no projections, no weight. |
| 12 | **Streaks and celebrations.** | A broken streak lowers later engagement regardless of actual behaviour. **[R]** ([Silverman and Barasch, 2023](https://www.colorado.edu/business/faculty-research/2023/04/19/or-track-how-broken-streaks-affect-consumer-decisions)) | "Days with entries: 6 of 7". No streak counter, no confetti. |
| 13 | **Nagging to come back.** | Epstein 2016: support return without "nagging notifications". Half of lapsed trackers felt guilt. **[R]** | Reminders off by default; no "we miss you". |
| 14 | **Assuming everyone tracks everything forever.** | "Abandonment is thus not always indicative of failure." **[R]** (Epstein 2016) | Lite mode; partial days are fine; the lite-mode offer rule already exists in the domain. |
| 15 | **Good and bad food labels.** | Apps "should not focus on … labelling someone or their behaviours as 'bad'". **[R]** (Eikey 2021) | No scores or colours on foods. "Energy-dense" in lite mode is a neutral filter, never shown as a judgment. |
| 16 | **Ads.** | Leading complaint in several apps' recent reviews, per a competitor's scorecard. **[R]** ([MyNetDiary scorecard, Nov 2026](https://www.mynetdiary.com/diet-app-scorecard-october-2026.html)) | None. |
| 17 | **Redesigns that move the diary.** | MyFitnessPal's 2026 "Today" redesign is reported as its top complaint. **[R]** (same scorecard, competitor-authored) | Keep the day view stable; put new things behind existing entry points. |
| 18 | **AI numbers presented as facts.** | Photo-logging apps underestimated meals by 250–345 kcal in a 2026 conference study (press coverage, not peer reviewed). **[R]** ([Newsweek](https://www.newsweek.com/popular-diet-tracking-apps-may-be-missing-hundreds-of-calories-study-finds-12252848)) | Later AI features only parse; numbers come from the database; results open as editable drafts. |
| 19 | **Leaking health data.** | 150 million MyFitnessPal accounts breached in 2018 **[R]** ([SEC filing](https://www.sec.gov/Archives/edgar/data/0001336917/000133691718000012/exhibit991march292018.htm)); FTC actions against GoodRx, Flo and Premom for sharing health data through SDKs **[R]** ([FTC, 2023](https://www.ftc.gov/news-events/news/press-releases/2023/02/ftc-enforcement-action-bar-goodrx-sharing-consumers-sensitive-health-info-advertising)). | No server by default, no third-party SDKs. |
| 20 | **Coach tools built for the web.** | Copy by hover; reviewers falling back to the website on a phone. **[V]** / **[S]** | Touch-first: menus and long-press, list-detail on tablets. |
| 21 | **Templates that overwrite per-client changes.** | Trainerize coaches ask for individual changes on top of master programs. **[S]** | Snapshot templates with an explicit "send new version". |
| 22 | **Slow review of many clients' logs.** | Requests for a weekly meals view. **[S]** | MVP: students with no entries for 2+ days first, and a read-only day view; a week overview is P3. |
| 23 | **Traffic-light rating of clients.** | Common in coach tools (Coach Catalyst, Nutrium). **[R]** | Flags with text; no red/green on intake. |
| 24 | **Coach and client as separate logins.** | Trainerize users log out to switch. **[S]** | One app, both roles at once. |
| 25 | **Consent buried in terms; sharing that is hard to stop.** | FTC 2022; EDPB 2023. **[R]** | Consent screen with preview; one place to change or stop. |
| 26 | **No account and no backup: "I lost everything".** | Not researched; inferred from our own no-account design. **[Rec]** | Automatic backup in P0; restore on reinstall; lost-phone table (6.5). |

---

## 8. Prioritized backlog

Revision 2 rebuilds the backlog by scenario. Revision 1 grouped it by screen, which left P0 scenarios that could not
be finished: a recipe portion with no portion sheet, goal bars with no goals, a dry/cooked promise with no switch.
Now each tier is a set of scenarios from 1.3, and every task a scenario needs sits in that scenario's tier. **[Rec]**

- **P0**: a usable app without the server (roadmap step 5). Scenarios U0 to U7 and U10 to U16, plus U18 (get my
  data back), each working end to end, including its empty, error and undo states.
- **P1**: completes v1 without the server: copy and repeat, the report, lite mode, reminders, export, polish.
- **P2**: the server-backed part of v1 (roadmap step 7): the student side and the coach MVP.
- **P3**: later, including "Coach at scale" and the items downgraded in Revision 2.

"Domain" marks work in `shared` that a screen depends on.

**P0 is done when** a tester on a clean phone can install, make a first log, set a kcal goal, log by search, scan
and quick add, log rice by its dry weight, cook a pot and log a portion from it, fix and undo an entry, then
reinstall and find everything back, with no dead end and no button that leads to a feature not built yet.

### 8.1 Build order **[Rec]**

| Step | What | Scenarios | Tier |
|---|---|---|---|
| 1 | Diary, search and fast input (with Foundation) | U1–U4, U7, U14, U15 | P0 |
| 2 | Scanner, first run to the first log, the kcal goal, automatic backup | U0, U5, U6, U16, U18 | P0 |
| 3 | Dry/cooked and recipes with pot weight | U10–U13 | P0 |
| 4 | Copy and the weekly report, then the rest of P1 | U8, U9, U17, U19 | P1 |
| 5 | Student side, with the server opt-in and keys it needs | S1–S4 | P2 |
| 6 | Coach MVP | C0–C4, C9–C11 | P2 |

Time to first log (5.1) is first measured at the end of step 2 and again after each later step, to catch any step
that slows the first run.

### 8.2 P0: usable without the server

**Foundation (with step 1)**

- P0 · Theme: brand source colour, light and dark schemes, custom macro colours.
- P0 · Bundle Inter (Regular, Medium, SemiBold; Latin and Cyrillic); type scale with tabular figures (4.2).
- P0 · Navigation shell with `NavigationSuiteScaffold`: Diary, Recipes, Report, More; edge-to-edge insets.
- P0 · Formatting layer: locale-aware numbers, units (g, oz), dates; input parsing that accepts "," and ".".
- P0 · String resources EN and RU with plural forms; no-break space between number and unit.
- P0 · Shared components: progress bar with goal mark and over-goal segment; list rows; amount field; Undo snackbar.

**A. Log what I eat (U1–U4, U7, U14, U15) · step 1**

- P0 · Day view: four meal sections, entry rows, daily totals, "at least" marker for incomplete totals.
- P0 · Date navigation: swipe on the day content, labelled arrows, calendar, week strip with a dot on days that have
  entries; focus moves to the date title after a change.
- P0 · Entry sheet: change amount, change meal, delete, repeat. Row custom actions: Edit, Repeat, Delete, Select.
  A bin button on every row deletes it at one tap, with Undo; multi-select from a long press or the day's menu;
  change the food and type calories and macros in the same sheet; "Clear this meal" (S5-03 part 1, 3.1).
- P0 · Undo snackbar for every logging action; undo from the entry sheet within 5 minutes.
- P0 · Extended FAB "Add food" and per-meal "+ Add", with the meal preselected by time of day.
- P0 · Add food: Recent and Frequent tabs and a visible search field, keyboard closed unless Recent is empty; row
  "+" logs the last amount (3.2).
- P0 · Stay on Add food after each add, with "Done (n)"; the search field is refocused after an add from results.
- P0 · Search results grouped as own items, foods, branded; state chip (raw, dry, cooked); kcal per 100 g.
- P0 · No-results state with nearest spellings, Scan, Add from label, Quick add (was P1; without it a first search
  can dead-end).
- P0 · Amount sheet: preselected amount, decimal keyboard, unit picker (g, oz), live nutrients, meal and date.
- P0 · Quick add of kcal and optional macros.

**B. Packaged food (U5, U6) · step 2**

- P0 · Scanner: automatic detection, torch, type the barcode, result as the amount sheet.
- P0 · Camera permission asked on first use, with a denied state that still allows typing the code.
- P0 · First-scan notice about the server lookup.
- P0 · Not-found, server-unreachable and offline-only states, each leading to Add from label.
- P0 · Add from label: name, serving, per serving or per 100 g, four values in label order, non-blocking check.
- P0 · Label servings and package as units for products.

**C. First run and goals (U0, U16) · step 2**

- P0 · Welcome screen with language, units and "Restore from a backup".
- P0 · First-log card on the diary until the first entry exists (5.1).
- P0 · Goal card after the first entry: one kcal field, Skip, Save.
- P0 · Domain: kcal and macro goals in the profile and database (one daily goal).
- P0 · Goals screen: kcal, macros in grams or percent, "adds up to" line, link to the USDA calculator.
- P0 · Diary summary with goals: calorie bar, macro bars, neutral over-goal state; "Set a goal" line when none.
- P0 · Time-to-first-log protocol for usability sessions and the closed beta (a test script, not app code).

**D. Don't lose my data (U18) · step 2**

- P0 · Domain: a versioned backup format covering the whole user database; restore that replaces only after
  confirmation.
- P0 · Local daily snapshots, last 7 kept, on by default.
- P0 · Android Auto Backup configured: include the user database, exclude caches and the food database, stay under
  25 MB; after a system restore the welcome screen is skipped.
- P0 · "Copy off this phone" to a folder picked by the user, written after changes at most daily; offered once after
  the third day with entries.
- P0 · Backup screen: state lines, Back up now, Restore with a preview of date and entry count; failure state on the
  More row.
- P0 · Welcome and Privacy wording for the phone's own backup (6.2, 6.5).

**More, settings, privacy (the P0 part)**

- P0 · More screen with a state line on each row.
- P0 · Settings: units, theme, language.
- P0 · Privacy screen: what leaves this phone, the online search switch (in Food databases), off-phone copy state,
  policy and source links.
- P0 · About: version, licence, source, privacy policy, "not a medical device" note.

**E. Raw and cooked (U10) · step 3**

- P0 · "I weighed it: dry / cooked" switch, remembered per food, with the factor line and its source (was P1).
- P0 · No-factor state: enter both weights, or type a factor, with range validation (was P1).
- P0 · My yields for one food, opened from "Change" on the factor line: measured, manual and reference factors; edit
  the manual one.

**F. Recipes with pot weight (U11–U13) · step 3**

- P0 · Recipes list with latest version, kcal per 100 g cooked, Log portion, Cook again.
- P0 · Builder step 1: ingredients with search, grams, running raw total.
- P0 · Builder step 2: choose a pot or "no pot"; add a pot inline.
- P0 · Builder step 3: scale reading, visible subtraction, validation against the tare.
- P0 · Result screen: cooked weight, yield, values per 100 g, Log a portion.
- P0 · Cookware list: add, rename, delete, with tare in g or oz.
- P0 · Recipe portion in the amount sheet: cooked grams, part of pot, as raw grams; shows which cooking is used (was
  P1, while "Log portion" that opens it was P0).
- P0 · Recipes tab in Add food (U12 goes through it; was P1).
- P0 · "Cooking" banner on the diary and the recipes list for an unfinished recipe (was P1).
- P0 · Raw ⇄ cooked switch on ingredients that have a pair (was P1).
- P0 · "Saved your factor" confirmation after a single-ingredient recipe (was P1; it feeds E).
- P0 · Domain: ask before discarding an unfinished recipe version when a new one is started (was P1; silent data
  loss otherwise).

### 8.3 P1: the rest of v1 without the server

**Copy and repeat (U8, U9) · step 4**

- P1 · Domain: copy a meal or a day to any date, not only today.
- P1 · Meal menu: copy from yesterday, copy to…, save as meal.
- P1 · Day menu: copy day from…, go to date.
- P1 · Multi-select entries: copy, move, delete, save as meal.
- P1 · Meals tab in Add food; log a saved meal in one tap.
- P1 · Saved meals list: log, rename, delete.
- P1 · Day templates (S5-03 part 2): save a day, edit it like a day, apply to one day, several days, weekdays for
  N weeks or until a date; add or replace; preview; one Undo; history with "Remove these entries".
- P1 · Copies between coach and student (S5-03 part 3): the coach shares its own diary per student (off by
  default); an entry, a meal, a day or a week of a shared day is copied into one's own diary on any days or weeks,
  add or replace, one Undo; two people can be coach and student of each other.
- P1 · A coach edits a student's diary (S5-03 part 4): the student's permission "Can edit my diary" (off by
  default, needs the full diary); the coach adds, changes and deletes entries on the student's day, copies own
  entries, days, weeks and templates to several students; the student sees who changed what and undoes it.

**Report (U17) · step 4**

- P1 · Domain: weekly aggregates over days with entries.
- P1 · Week screen: daily kcal bars with a goal line, macro averages, days with entries, tap a day to open it.
- P1 · Week start from the locale and the Android regional preference.
- P1 · Text equivalent and TalkBack labels for the chart.

**Faster and more precise logging**

- P1 · Typed shortcuts: "oatmeal 60g" pre-fills the amount; "+350 p20" offers a quick add.
- P1 · Source label on the food sheet (USDA Foundation, SR Legacy, FNDDS, Branded, Open Food Facts, yours).
- P1 · Household portions (cup, tbsp) where the food data has them.
- P1 · Keep the scanner open after logging for the next product.
- P1 · "These values look wrong" state for implausible product data.
- P1 · Lite mode: kcal and protein summary; the one-time lite-mode offer; the setting.

**Recipes and my data**

- P1 · Recipe detail: versions, Edit (new version), Archive.
- P1 · Weight-only recipes with their own result state.
- P1 · My yields as a full list of foods.
- P1 · My products list: edit or delete products added from labels.

**Other**

- P1 · Reminders: per-meal times, off by default, skip if logged, notification permission on first enable.
- P1 · Export CSV with a date range (U19).
- P1 · Crash report viewer with Copy, Save and Share; nothing sent by the app.
- P1 · Settings: "left / eaten", dynamic colour, diary time zone.
- P1 · Language setting (System, English, Русский) wired to Android per-app language.
- P1 · Debug option that pads strings to test Russian-length layouts; previews at 200 % font scale.
- P1 · Tablet layouts: navigation rail; two-pane diary with add-food.

### 8.4 P2: server-backed v1

**Server opt-in and keys (built with step 5)**

- P2 · "Turn on" confirmation screen for coach mode and device sync; its short form inside the invite screen.
- P2 · Recovery phrase: show, copy or save, confirm three words, view again, occasional re-check. Required for coach
  mode; a deferred, dismissible offer for students; optional at device linking (6.5).
- P2 · Turn off and delete this phone's ID from the server.
- P2 · Privacy screen states for coach and sync, with the "what the server sees" details.
- P2 · Backup includes the coach's plans, templates and student list; keys only through the phrase; students'
  diaries excluded.

**Student (S1–S4) · step 5**

- P2 · Accept invite: one screen with access levels (least preselected), server disclosure, equal buttons; 3
  actions, no recovery phrase.
- P2 · "See exactly what the coach will get" preview from real recent data.
- P2 · Coach and sharing: current level, change, stop sharing, leave coach.
- P2 · Planned meals inside the diary with "Ate as planned", edit and skip; undoable like any log.
- P2 · Read-only goals when a coach's plan sets them.

**Coach MVP (C0–C4, C9–C11) · step 6**

- P2 · Coach mode toggle that adds the Students destination, after the recovery phrase is confirmed.
- P2 · Invite: QR and link, pending invites, cancel an invite, "Invite again" for a student who lost the phone.
- P2 · Student list: search; students with no entries for 2+ days first, flagged with text; rows by access level.
- P2 · Student detail: Day, Plan, Access, with explained locked tabs.
- P2 · Student's day: read-only, with date navigation and the plan as a toggle.
- P2 · Plan editor, phone: days, meals as dishes (foods) or targets, live totals, copy a day inside the plan.
- P2 · Templates: save a plan as a template; new plan from empty or from a template.
- P2 · Send states: draft, sent, received, waiting; edit a sent plan as a new draft.
- P2 · Remove a student, deleting their data from this phone; "stopped sharing" state.
- P2 · Restore on a new phone with the phrase: connections resume and students' phones re-send shared data.

**Device sync (after the coach MVP)**

- P2 · Link a device by QR with screen-lock check and history choice.
- P2 · Devices list with last active and Remove.

### 8.5 P3: later

**Coach at scale** (after feedback from coaches using the MVP)

- P3 · Groups: create, rename, add and remove students; group filter chips.
- P3 · Multi-select bulk actions on the student list.
- P3 · Other sorts; optional tolerance band around the plan for the flag.
- P3 · Overview tab (week chart against the plan) and Recipes tab.
- P3 · Followed, changed, added and skipped states on the student's diary.
- P3 · "Start from": another student's plan, a diary day, the previous plan.
- P3 · Copy a meal, day or week across plans, students and groups, with add or replace.
- P3 · Scale a plan to a calorie level with preview, rounding and locked items.
- P3 · Assign a template to students and groups with a start date; "send this version to students who have the old
  one" after a template edit.
- P3 · Tablet: week grid with a totals pane; list-detail for students.
- P3 · The coach's recipes inside plans.
- P3 · Comments on days and meals.

**Downgraded in Revision 2**

- P3 · Activity log of outgoing requests (was P1; no precedent, and today there is one call to log).
- P3 · Domain and screen: per-weekday goals (was P1, part of the goals task).
- P3 · XLSX export (was P1; CSV covers spreadsheets).

**Other later work**

- P3 · iOS: VoiceOver pass, Dynamic Type, system language via Settings.
- P3 · Domain: carry fibre, sugars and sodium into diary snapshots and show them on demand.
- P3 · Text and voice input with server-side parsing, shown as an editable draft.
- P3 · Label photo to values (on-device text recognition), opened as an editable form.
- P3 · Import a recipe from a link, with a send notice and an editable draft.

---

## 9. Open questions

These came up during research and need a product decision. Each is noted where it first matters.

1. **Template edits.** We recommend snapshot templates with an explicit "send new version" (3.10). The product
   document lists this as open. The MVP needs only snapshots; propagation is P3.
2. **Brand colour and name.** The theme needs one source colour; the name is still open in the product document.
3. **Very low goals.** Show nothing, or one neutral line with a link to general guidance? The evidence argues
   against warning messages, and the app has no weight to judge "low" by (3.6).
4. **Recovery phrase format.** 12 words is assumed; the cryptographic design decides (6.5).
5. **"Needs a look" tolerance.** The MVP flags only "no entries for 2 or more days". Whether deviation from plan
   should be a flag at all is decided after coaches use the MVP.
6. **Coach logging for a student.** Open in the product document; the screens here assume view-only.
7. **Continuous scanning.** No competitor documents it; confirm with users before making it the default (3.4).
8. **Plan scaling.** No reference design exists; test the preview and locked-item model with real coaches (3.10,
   P3).
9. **Android Auto Backup.** We recommend keeping it on for zero-setup restore (6.5). It does take data off the phone,
   end-to-end encrypted only when a screen lock is set. Confirm this fits the product's privacy promise, or turn it
   off and rely on the user-picked folder alone.
10. **Encryption of the off-phone copy.** Encrypting the folder copy needs a secret the user keeps; leaving it
    unencrypted puts a readable diary in the user's chosen folder (6.5).
11. **Keyboard on open in Add food.** Closed when Recent has items is our recommendation (3.2); confirm in usability
    tests.
12. **Time-to-first-log target.** Under 60 seconds at the median is a starting guess; set it from the first
    sessions (5.1).

Decided in Revision 2 and removed from this list: the font (bundle Inter, 4.2) and the activity log (P3, 3.12).

## 10. Research gaps

Topics the research did not settle. Do not treat the document as evidence on these.

- Bottom-tab names and day-screen layouts of MyFitnessPal, Cronometer, Lose It!, Yazio and FatSecret: their help
  centres blocked reading, so these rest on snippets or were not found.
- Any coach app's client list on a phone or tablet.
- "Remaining" against "consumed" framing; trust effects of "stored only on this device" wording.
- How TalkBack and Russian text-to-speech read unit abbreviations.
- Whether `tnum`, custom accessibility actions, and the adaptive navigation suite behave correctly on iOS in Compose
  Multiplatform.
- A Russian-specific text-expansion figure; a published rule for Б/Ж/У abbreviations.
- Material's own pages on `m3.material.io`, which could not be read; Material facts come from Android developer
  documentation and androidx sources.
- Several primary papers were reached only through abstracts, university summaries or press coverage (Harvey 2019,
  Eikey and Reddy 2017, Linardon and Messer 2019, the 2026 photo-logging study). Their figures are either omitted
  here or marked.

## 11. Method

1. Read the product document, the app README and the `shared` module.
2. First pass: an automated research harness searched six angles, read 29 sources, extracted 125 claims and put 25
   through a three-vote adversarial check; 24 survived. These are the **[V]** items. They cover logging speed,
   MacroFactor's raw and cooked advice, Cronometer's logging features, coach meal-plan builders and Android
   navigation.
3. Second pass: six focused research passes (consumer tracker screens, coach apps, Material 3 and accessibility,
   privacy and encryption UX, category mistakes and lifecycle states, EN/RU localization) read primary sources and
   returned quotes. These are the **[R]** and **[S]** items. They were not adversarially checked.
4. Recommendations (**[Rec]**) were then written against the product constraints and the domain code.
5. Revision 2 (7 Dec 2026) applied a review of priorities, onboarding, gestures, coach scope and backup (see the
   changelog). Its only new source is the Android Auto Backup page, read once (**[R]**).

Contrast ratios for the macro colours were calculated by us with the WCAG formula, not taken from a source.
