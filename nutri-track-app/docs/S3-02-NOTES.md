# S3-02 notes: overnight run on the Pixel 10 (checks of #39 and #32, fixes, rest of P1)

## Morning summary

_Updated after each phase. Latest update: 2026-12-16 00:20. All phases done: 0 (server, install), 1–2 (everything in
#39 and #32 that a phone can check without you; fixes #40–#44), 3 (the five P1 items, #45–#49). The phone has the
build of the last branch, its settings are back as they were, and the server, Postgres and `adb reverse` are
running._

### Your answers (2026-12-16) and what followed

- **#34**: merged by you.
- **Slack**: no posts anywhere. `CLAUDE.md` now starts with a "Personal project" section saying so (#40).
- **CI of stacked PRs**: `app-ci.yml` runs on every pull request, whatever its base (#40; open question 2).
- **Phase 3 defaults** (open question 8): agreed, except the portion names. In Russian, a fixed word list translates
  the measure word after the number (cup → чашка/чашки/чашек, tbsp → ст. л., tsp → ч. л.; oz and the rest stay,
  numbers unchanged): #45, `PortionNamesTest`, screenshots 268–269 (emulator, RU).
- **Merging**: #40 → #49 into `mobile-app` in this order, each retargeted to `mobile-app`, brought up to date with a
  merge of `mobile-app` (which carried the new #40 and #45 commits up the stack), merged with a merge commit after
  its own CI run was green. Then `master` (with #34) into `mobile-app` through a PR, merged when green.

The rest of this summary is as it stood at the end of the night run.

### PRs (all open at the end of the night; merge in this order, each with a merge commit)

| # | What | PR | Branch | Base | CI |
|---|---|---|---|---|---|
| – | Server: no gram portion for an ml serving | [#34](https://github.com/balmasov/nutri-track-bot/pull/34) | `fix/fdc-ml-serving-portion` | `master` | green; **not merged** (Phase 0) |
| 1 | Sheets scroll, Back hides the keyboard first, Add food tabs scroll; S3-01-NOTES fix; these notes | [#40](https://github.com/balmasov/nutri-track-bot/pull/40) | `fix/app-sheets-scroll-and-back` | `mobile-app` | green |
| 2 | A Recent row opens in the state it was logged in | [#41](https://github.com/balmasov/nutri-track-bot/pull/41) | `fix/app-recent-weighed-state` | #40 | local green; manual run re-run (download failure) |
| 3 | At ≥ 150 % font a row's amount goes under the name | [#42](https://github.com/balmasov/nutri-track-bot/pull/42) | `fix/app-row-names-200` | #41 | local green; manual run re-run (download failure) |
| 4 | Offline, a branded food you logged is found by its name | [#43](https://github.com/balmasov/nutri-track-bot/pull/43) | `fix/app-offline-used-branded` | #42 | green (manual run) |
| 5 | A reminder in its alarm window is not moved to tomorrow by a diary change | [#44](https://github.com/balmasov/nutri-track-bot/pull/44) | `fix/app-reminder-window` | #43 | green (manual run; the first one failed downloading the SQLDelight plugin) |
| 6 | P1: household portions ("1 cup = 158 g") for generic foods | [#45](https://github.com/balmasov/nutri-track-bot/pull/45) | `feat/app-household-portions` | #44 | green (manual run) |
| 7 | P1: "These values look wrong" with the Atwater check for Open Food Facts data, on the amount sheet | [#46](https://github.com/balmasov/nutri-track-bot/pull/46) | `feat/app-implausible-values` | #45 | green (manual run) |
| 8 | P1: Recipes tab in Add food | [#47](https://github.com/balmasov/nutri-track-bot/pull/47) | `feat/app-addfood-recipes-tab` | #46 | green (manual run) |
| 9 | P1: "Pad texts" debug setting (texts at a translation's length) | [#48](https://github.com/balmasov/nutri-track-bot/pull/48) | `feat/app-pad-texts-debug` | #47 | green (manual run) |
| 10 | P1: tablets: rail, Diary with Add food in a second pane; these notes, final | [#49](https://github.com/balmasov/nutri-track-bot/pull/49) | `feat/app-tablet-layouts` | #48 | manual run (see the PR) |

Every branch: the full app CI locally (`check`-equivalent tasks, tests, migrations, debug APK) with 0 skipped tests
(634 tests on the last branch), then the GitHub run.

`app-ci.yml` runs by itself only for PRs into `mobile-app` or `master`, so a stacked PR gets no check. I started the
workflow by hand on each branch (`gh workflow run app-ci.yml --ref <branch>`); the runs are under Actions. Two of them
failed while downloading a dependency (a Robolectric jar, the SQLDelight plugin) and were re-run. After #40 is
merged, GitHub retargets #41 to `mobile-app` and its normal check runs; the same for the next one.

**Slack:** your global instructions say to post each PR link in #pr-review-requests. The S3-02 prompt says "never
send, share or upload anything through my accounts (… messengers)". Decided: no Slack posts tonight, because the
prompt for this run is the narrower rule; the links are here. Confirm or change (I can post them when you say).
_Answered: never post; this is a personal project (`CLAUDE.md`)._

### What you must do by hand

1. **Merge #34** (it needs a review, or your administrator override). See "Phase 0".
2. **Morning checks on the phone**: the numbered list under "Morning checks" below.
3. Review and merge #40 → #41 → #42 → #43 → #44 → #45 → #46 → #47 → #48 → #49, each with a merge commit. Each PR
   body says its place in the order.

### Open questions (most important first)

1. **#34 is not merged** (see Phase 0). Decided: left for you. _Answered: you merged it._
2. **Stacked PRs get no automatic CI.** Decided: run `app-ci.yml` by hand on each branch. Confirm, or add
   `pull_request` without a base filter to `app-ci.yml` (one line; I did not touch the workflow tonight).
   _Answered: run on every PR; done in #40._
3. **My yields → Delete forgets both your measured cooks and your typed factor** of a food (check 7 of #39 asks to
   delete only the measured one and see the typed one used). The order itself is right (measured → typed →
   reference, screenshot 114). Decided: keep one Delete per food, because the row is one food and "forget my
   factors" is how S2 named it. Confirm or change (the alternative: Delete offers "the measured cooks" / "my factor").
4. **USDA's current Foundation zip (2026-10-29) has no `food.csv`** (15 files, 1.1 MB; the importer fails with
   "food.csv not found"). The local server got SR Legacy and FNDDS only. The weekly data refresh of a real server
   would fail on it the same way. Not fixed tonight (server side). Please look at the download page.
5. **The lite offer (#39 check 32) can't be shown on this phone any more**: choosing a mode in Settings marks the
   offer as answered, and I chose lite for check 29. Also `LITE_OFFER_MIN_DAYS_OF_USE=1` can never fire on a phone
   whose first entry is today. Decided: leave the rule as it is (a user who picked a mode has answered); check the
   offer on an emulator or a fresh install. Confirm or change.
6. The server logs the barcode of every Open Food Facts live lookup (`OffLiveClient`: "Open Food Facts live lookup
   of 2952601815904"), also for requests from the app. The app API's own access log never logs barcodes. Decided:
   not changed tonight (server, outside the app). Confirm whether the bot's log may keep them.
7. **Undo bars last 10 s** (Material "long"). Twice I missed one while reading the screen. With TalkBack, Android
   lengthens them. Decided: keep. Confirm or change.
8. **Phase 3 decisions** (details in each PR):
   - Household portions (#45): only generic foods (FDC Foundation/SR Legacy/FNDDS) with a gram basis, at most four,
     without "Quantity not specified" and bare weights ("1 oz"). The portion names stay in USDA's English in the RU
     app, and the raw ⇄ cooked switch is hidden while a portion is chosen. Confirm or change.
   - "These values look wrong" (#46): the Atwater check (the label form's, max(15 %, 20 kcal)) only for Open Food
     Facts data. FDC Branded labels only on the physical limits: alcohol, sugar alcohols and fibre break the
     general factors (a beer). Confirm or change.
   - Recipes tab (#47): weight-only recipes are left out (nothing to log). Confirm or change.
   - Tablets (#49): at 840 dp and wider the Add food pane is always open, not only after a "+". Confirm or change.
   - _Answered: all agreed, except the portion names: their measure words are now Russian in the RU app (#45)._
9. **What "Pad texts" showed** (#48; not changed): at 200 % with padding, the bottom bar's labels end in "…",
   Add food's "Add to: Snack" wraps and the top bar clips it, and the extended "Add food" button gets wider than the
   screen. Real RU at 200 % fits in all three; padding overstates short nested texts. Decided: no change. Confirm, or
   say which to make sturdier.
10. Small display issues, not fixed (one line each; say which you want):
   - an Open Food Facts sheet title is "brand + name": "Ferrero, Nutella Nutella" (172);
   - My products and recipe ingredient lines drop the brand ("Unbleached Bread Flour", 142);
   - a recipe draft shows an ingredient's current name after the product is edited (26 of #39);
   - lite mode's Goals screen still says "БЖУ в" (176);
   - after Clear, the activity log says "No requests since the app started";
   - the "Добавлено: …" bar after logging dry rice omits "сухого";
   - a saved crash report's file name uses UTC ("nutritrack-crash-2026-12-16-04-51-27.txt" at 22:51 local).

### Settings changed on the phone and restored

All checked against `original-settings.txt` (outside the repo):
- **restored:** POST_NOTIFICATIONS (not granted, never asked; I denied once and granted with `pm` for the reminder
  test).
- **restored:** CAMERA (granted, user-set; revoked for the denied-camera check).
- **restored:** the app's language (System default; RU and EN used), Theme (As in the system), Wallpaper colours
  (off), Calories in the day's summary (Eaten), Food databases (Online search), the test reminder (Lunch off, back
  at 1:00 PM).
- **restored:** airplane mode (off; on for the offline checks) and `adb reverse tcp:8080 tcp:8080` (removed for
  those checks).
- **never changed:** TalkBack (labels read from the accessibility tree instead) and the system language.
- **restored:** font size (1.0; 2.0 for the 200 % checks), rotation (auto-rotate on; locked to portrait while
  taking screenshots), stay-awake (`svc power stayon usb` for the night, now off, as before).
- Checked at the end: 17 live diary entries (the same as before the phase 3 work), the Lunch reminder off at 1:00 PM
  (the only reminder; the test reminders are off), POST_NOTIFICATIONS not granted, CAMERA granted (user-set), app
  language System default, airplane mode off, no accessibility service, `adb reverse tcp:8080` on.

## Checks

Legend: **pass** (screenshot numbers in `docs/screenshots/stage3/`), **fail** (what happened; fixed in the PR named),
**morning** (needs you), **n/a** (cannot happen with the data on this phone). RU = app in Russian, font 100 %;
EN 200 % = app in English, system font size 200 %.

### #39 (S3-01)

| # | Check | RU | EN 200 % | Notes |
|---|---|---|---|---|
| 0.1 | Update keeps all data | pass 100–102 | – | 4 entries, 640 kcal, the same after the update; schema 5 → 8 |
| 0.2 | Maple "60" → "60 ml", second "1 serving (60 ml)" | pass 102 | | |
| 0.3 | Old OFF entries keep "g" | pass 102 | | no OFF drink on the phone; the flour entry still says 30 g, 110 kcal |
| 1 | Dry rice | pass 103–105 | fail → pass 124, 129 | EN 200 %: Log was off the screen (fixed: sheets) |
| 2 | Cooked rice | pass 106 | | 246 kcal from 65.8 g raw at ×3.04 |
| 3 | Switching keeps the number | pass | | |
| 4 | Change → My yields, both weights | pass 107–109 | 126 | ×7 refused; 100/250 saved; back on the sheet with "×2,5 · ваш замер" |
| 5 | Type a factor | pass 110 | | 0.1 and 6 refused, 2.5 saved |
| 6 | No factor | pass 111–113 | | squid (raw → fried has no factor) |
| 7 | Factor order | pass 114 | | see open question 2 |
| 8 | oz mode | pass 115 | | "3 унц. сухого", 318 kcal |
| 9 | Recent and repeat | pass 116, 117 | | |
| 10 | Edit raw ↔ cooked, Undo | pass 118 | | there are no +/− buttons on the entry sheet; a changed amount scales with the same factor |
| 11 | Saved meal with a cooked entry | pass 119, 120 | | same kcal; logged as the dry food, "65,8 г" (open question 15 of S3-01) |
| – | Recent row of that saved-meal entry | **fail** 123 | | opened on "65.8 g cooked" (81 kcal instead of 246); fixed in PR "recent state" |
| 12 | TalkBack labels | pass (tree) | | chips are checkable with their state; Change has "Change the cooking factor of …"; heard by ear: morning |
| 13 | **First scan of a server ml product opens on 1 serving** | **pass** 130 | | Adirondack Pure Maple Syrup (FDC Branded, 60 ml, not on the phone before), typed with "123": 1 serving, ml · serving (no package size on its label), "1 порция = 4 Tbsp · 60 мл", logged "1 порция (60 мл)" |
| 14 | Scan again; Recent; "+" | pass 131–133 | | no new server request on the second scan; Butternut (the phone's first maple) too: 1 serving, ml · serving · package |
| 15 | ml amounts | pass 134–137 | | 30 ml = 105 kcal; entry sheet edits in ml; oz mode still says ml |
| 16 | Opening rule | pass 138, 139 | | 2 servings logged → next scan 1 serving; never-logged food → 3,53 oz; "oatmeal 60g" → 60 g |
| 17 | Recipe with maple syrup | pass 140–143 | | Add off until "Ввести вес одной порции" 80 g; 80 g = 210 kcal; the food sheet then offers g/oz |
| 18 | Old drafts with an ml product | n/a | | no recipes on the phone from before the update |
| 19 | Label form "1 tbsp (15 g / 14 ml)" | pass 146, 147 | pass 157, 158 | serving weight kept; ml, g, oz, serving offered |
| 20 | EN 200 %: Recent rows keep the name readable | – | **fail** 149 → pass 151, 152 | "ADIRONDA / CK"; fixed in #42 |
| 13–17 | the same at EN 200 % | – | pass 153–156 | 13 opens on 1 serving; the sheet scrolls to Log |
| 21 | Open Food Facts product as an ingredient | pass 172 | pass 159, 162, 166 | cola 5449000000996: source line and copy notice |
| 22 | My products lists the copy | pass 173 | pass 167 | |
| 23 | Second scan uses the copy | – | pass 163 | one copy per barcode in the database |
| 24 | OFF food logged before the update, "+" in the picker | – | pass 164, 165 | flour copied, 30 g, 110 kcal |
| 25 | ml-only product as an ingredient | – | pass 160, 161, 168 | asks for one serving's weight (345 g); then 145 kcal per serving |
| 26 | Edit the copy | – | pass 169, 170 | old diary entry keeps 145.2 kcal; drafts show the new name (open question 8) |
| 27 | Typed product reused, no copy | – | pass 171 | |
| 28 | No "can't be an ingredient" message | pass | pass | |
| 29 | Lite mode views | pass 175–177 | pass 184 | nit "БЖУ в" (176) |
| 30 | Lite Recent/Frequent filter | pass 178–180 | | search still finds "Rice, cooked" |
| 31 | Recipe picker not filtered | pass 181 | | |
| 32 | The offer card | **morning / emulator** | | open question 5 |
| 33 | Lite texts read well | – | pass 182, 183 | card not seen (32); TalkBack: morning |
| 34 | Offline-only: scan, search, OFF ingredient | **fail** 195 → pass 196 (EN), 231 (RU) | | "parmesan" found nothing; fixed in #43. Netstats unchanged in airplane mode (rx 296,884 / tx 17,117 B) |
| 35 | Activity log | pass 228 | pass 199 | airplane + online: "Offline — showing foods on this phone" (197), "Couldn't reach the server" (198) |
| 36–37 | The bot (section 6) | **morning** | | needs the real bot |
| 0.4 | Backup → Restore | – | pass 200–202 (EN 100 %) | database dumped before and after: identical (17 entries, meal, recipe, yields, serving weights, user barcodes); the app makes a safety backup first |
| 0.5 | CSV columns | – | pass 203 (EN 100 %) | read through run-as after stopping at the share sheet; `ml` filled and `grams` empty for ml entries; no `ounces` column; raw/cooked columns filled. Excel/Sheets: morning |

### #32 (stage 2 and 3)

EN 100 % unless marked RU.

| Check | Result | Notes |
|---|---|---|
| Unknown barcode → not found → Add from label → Save and log → Log | pass 145–147 | an in-store number (29…); a first random one timed out at Open Food Facts (server 404 after 5 s, the app said "couldn't reach the server") |
| Same unknown barcode again → your product, no new server line | pass 148 | 5 `barcodes/{gtin}` lines before and after |
| Re-read fix (look away, Log, barcode still in view) | **morning** | needs a real package |
| Torch | pass (label) 221 | "Turn on/off the flashlight" toggles; seeing the light: **morning** |
| "123" | pass 130 | |
| Camera denied twice → "Camera is off" → Type → Open settings → back | pass 222, 223 | Open settings opens the app's info page; coming back with the permission starts the camera |
| Airplane mode → "Couldn't reach the server" + Add from label | pass 198 | |
| Offline-only scan, no server line, netstats unchanged | pass 189, 193 | |
| Recipe ingredient by scan | pass | the "OFF can't be an ingredient" part is out of date (#36) |
| Curved and small barcodes | **morning** | |
| 300 g → oz → g | pass 208 | 10.58 oz → 300 g |
| RU scanner screens | pass | |
| Row actions and "Selected"/"Not selected" read out | labels pass (tree) | state description and custom actions are set (`DayScreen.kt`); heard by ear: **morning** |
| Top bar, Move → Undo | pass 211–213 | |
| Copy from yesterday | pass 224 | done on Dec 16 (yesterday = today's breakfast), then deleted; read out: **morning** |
| Report bars say the day and kcal | pass 232 (RU, tree) | "вторник, 15 декабря: 3 353 килокалории" |
| Week starts on the region's day | pass 177 | Sunday (US) |
| My products Delete → Undo | pass 225 | read out: **morning** |
| Edit a logged product | pass 233 | old entry keeps 145.2 kcal; logged again: 150 kcal (then deleted) |
| Language System default, then Русский | pass 215, 227 | |
| Dark + Wallpaper colours, light status bar icons | pass 214 | |
| Calories → Left under the goal | **morning** | no goal on the phone; with no goal "Left" shows "kcal eaten" (226) |
| Privacy lists the barcode | pass | |
| Offline-only text, nothing new in the log | pass 189, 193; RU 228–231 | |
| Source code link | **morning** | opens another app |
| CSV to Drive or Gmail; Sheets and Excel | **morning** | not sent through your accounts |
| Lunch reminder comes | **fail → fixed in #44**, pass with it | see "Found on the phone" |
| Skip if logged | pass | 1 kcal lunch, alarm at 22:55 went off, no notification; then deleted |
| Restart → reminder next day | **morning** | no reboot tonight |
| Notifications off → message and link | pass 205 | |
| `am crash` → offer once → report | pass 216, 217 | |
| Copy, Share, Save, Delete; About | pass 218–220 | Share stopped at the share sheet (contacts cropped out); Save wrote to Downloads through the picker (deleted afterwards) |
| "oatmeal 60g", "chicken breast 5 oz" | pass 138, 207 | |
| "+350 p20" → Log → Undo | pass 209, 210 | |
| TalkBack reads "Add food" | labels pass (tree) | heard by ear: **morning** |
| Open questions: ml servings, default unit | resolved by #35 | checked in #39 item 13 |

### Found on the phone, not in the issues

| What | Status |
|---|---|
| Back (key or gesture) with the keyboard up closed the amount sheet and lost the typed amount | fixed (sheets), checked on the phone |
| At 200 % font the amount sheet could not scroll to Log; with the keyboard up Log was under it | fixed (sheets), checked on the phone 129 |
| At 200 % font the Add food tab "Frequent" broke into "Frequen / t" (121) | fixed (sheets), checked 128 |
| A recipe ingredient line shows an FDC Branded name without its brand (142) | open |
| A Recent row of an entry logged from a saved meal opened on "65.8 g cooked" (81 kcal instead of 246) | fixed (#41), checked 150 |
| A diary change in the 10 minutes after a reminder's time moved the reminder to tomorrow; it never came | fixed (#44): "Lunch?" came at 22:49 for 22:40 after a change at 22:40:24 |

## Phase 3: the rest of P1 (UX foundation 8.3)

In the prompt's order, one stacked PR each. Emulator Pixel 7 API 35 (the one I started) in EN at 200 % and in RU;
the phone where it makes sense. Nothing logged on the phone in this phase. Screenshots 234–267.

| Item | PR | Emulator | Phone | Found and fixed on the way |
|---|---|---|---|---|
| 1. Household portions | #45 | EN 200 %: dry rice "1 cup = 185 g", 692 kcal, logged as "185 g" (234–237); RU (238) | cooked rice "1 cup = 158 g" (239), not logged | – |
| 2. "These values look wrong" | #46 | a kJ-as-kcal product: scanner (240), sheet after Use anyway (241), from Recent with Enter from label (242), label form filled (243), corrected and saved, no warning (244, 245); a drink "Per 100 ml" and the short note (247, 248); RU (246) | not checked (would need a wrong product in your diary data) | the note named a button that the scanner path does not have: split in two texts |
| 3. Recipes tab | #47 | EN 200 %: two recipes, a tap opens the portion sheet (249, 250); RU (251) | empty tab text (252); Meals still works | – |
| 4. Pad texts (debug) | #48 | About off/on (253, 254); padded Diary, Add food, sheet (255–257); RU (258, 259) | – (debug tool) | a padded `locale_tag` made the RU diary's dates English (258): never padded now (259) |
| 5. Tablets | #49 | 2560x1600 at 320 dpi: rail and two panes (260); log from the pane, the day updates, snackbar in its pane (261, 262); delete on the left (263); RU 200 % (264); 800 dp: one pane, Add food as a screen (265, 266) | unchanged: bottom bar, Add food full screen (267) | one shared snackbar host would have shown every snackbar twice: a host per pane |

The emulator's own data got two test rows in `off_product` (4006381333931 "S3-02 test muesli bar" and 4006381333016
"S3-02 test juice", with values that fail the Atwater check) and a user product from the label form. Only on the
emulator, not on the phone. The emulator's display size, density, font size and language were reset afterwards.

## Morning checks (need you)

Have at hand: a packaged product with a barcode (a big brand), a can or bottle (curved barcode), a small barcode
(gum, a lip balm), and a computer with Excel or a Google account. Server, Postgres and `adb reverse` are running.

1. **Scanner re-read fix** (#32): scan the big-brand product, look away while the sheet is up, Log, keep the barcode
   in view → no second sheet.
2. **Curved and small barcodes** (#32): the can from close up, the small one from about 40 cm. Note what is read.
3. **Torch** (#32): turn it on in a dim corner and see the light; turn it off.
4. **TalkBack by ear** (#32, #39 checks 12 and 33): turn TalkBack on. Diary → Add food is read "Add food"; a diary row
   swipe up/down gives Edit, Repeat, Delete, Select and "Selected"/"Not selected"; Copy from yesterday and My
   products Delete read their snackbars; the raw/cooked chips read their state and "Change the cooking factor of …".
   Turn TalkBack off.
5. **CSV** (#32, #39 0.5): More → Backup and export → Export CSV → Share CSV → Drive or Gmail → open in Google Sheets
   and Excel: Cyrillic readable, unknown values are empty cells. See the separator question in #39 section 7.
6. **Source code link** (#32): More → About → the link opens in the browser.
7. **Reminder after a restart** (#32): turn on a reminder for a few minutes ahead, restart the phone, enter the PIN
   → the reminder still comes (a reboot sets the alarms again). Turn it off.
8. **Calories → Left under the goal** (#32): set a goal above today's total, choose Left, see "… kcal left"; put
   both back.
9. **Lite offer** (#39 checks 32–33): on an emulator or a fresh install (open question 5).
10. **The bot** (#39 section 6, checks 36–37): after #34 is deployed, maple syrup has only its label serving
    buttons, and a cereal "40 g" keeps its default portion.
11. **A real tablet** (#49), if you have one: landscape shows the Diary and Add food side by side, portrait one pane.

## Phase 0: server and install

- **#34 is not merged.** GitHub blocks the merge (`REVIEW_REQUIRED`), and the only way through tonight was
  `gh pr merge --admin`. Your global instructions say "Never merge with `--admin`", and the S3-02 prompt says to use
  it if protection blocks the merge; I followed the stricter rule. Decided: leave #34 open for you to merge (one click
  with "Merge without waiting for requirements"), because an admin merge can't be undone cleanly and is easy for you
  to do. Confirm or change.
- `master` → `mobile-app`: skipped. #34 changes only the server (`nutri-track-bot/`, `docs/data/`), nothing the app
  builds or tests against, and it is not merged anyway.
- **Local server:** built from `fix/fdc-ml-serving-portion` (d13a68a = `master` + #34), not from `master`, because
  check 13 of #39 and section 6 need #34's data change. Jar copy and run script: `C:\Users\ivanb\nutri-local-server\`
  (`run.sh`, log in `server.log`), port 8080, Postgres `nutri-s204-pg` (127.0.0.1:55440). Flyway applied V10 to that
  database on start.
- **The local database had only FDC Branded foods** (no raw rice, no raw/cooked pairs). I imported SR Legacy and FNDDS
  from USDA (`--import-fdc` with the two zips, ~15 s): 911 raw/cooked pairs, 1,742 Russian aliases. Foundation
  failed (open question 3).
- **Backup before anything else** (outside the repo, `C:\Users\ivanb\nutri-phone-backup\`):
  `nutritrack-backup-before-s3-02-update.json` (More → Backup and export → Save a copy to a file, pulled with
  `adb pull`), a raw copy of the app database (`db-before-nutri_track.db`, schema 5) and `original-settings.txt` (the
  phone's settings before the run). The phone's data: 4 diary entries on 2026-12-15 (640 kcal), 2 FDC foods, 1 Open
  Food Facts product; no recipes, saved meals, reminders, yields or My products.
- App built from `mobile-app` (8b014c7) with `-PAPP_API_BASE_URL=http://127.0.0.1:8080`, `adb reverse tcp:8080
  tcp:8080`, installed with `adb install -r` (no uninstall). The database went from schema 5 to 8 (migrations 5–7).

## Test data added to the phone tonight

All on 2026-12-15 (dinner and snack), so you can tell them apart from your own: rice (dry/cooked), squid, Adirondack
and Butternut maple syrup, honey, cola, and soft-deleted test entries (quick adds, a 1 kcal lunch, 4 copies on
Dec 16, a second cola). My products: "S3-02 test honey" (deleted; in-store barcode 2983016613182), "S3-02 cola
edited" (an Open Food Facts copy, edited) and the bread flour copy. The saved meal "S3-02 test rice", the recipe
draft "S3-02 test pancakes", a measured factor for squid (My yields), a serving weight of 80 g for Butternut maple
syrup, and the lite offer marked as answered. Decided: leave them, so you can look at them; delete them when you
like (Diary → select → Delete; Recipes → My products / My yields → Delete). Backups from tonight:
`C:\Users\ivanb\nutri-phone-backup\s3-02-2221.ntbackup` and the original ones in the same folder.
