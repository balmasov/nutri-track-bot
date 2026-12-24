# NutriTrack Android — UI/UX audit rulebook

Version 1.0 · 23 Dec 2026 · complements `UX-FOUNDATION.md` (Revision 2 + implementation notes). Sources checked on 23 Dec 2026 unless marked †.

## 1. Introduction

### 1.1 Scope

This rulebook is a checklist for auditing the NutriTrack Android app. It covers phone, foldable and tablet builds (Kotlin Multiplatform with Compose Multiplatform, Material 3), the US market first, English and Russian, grams and ounces. It covers every shipped surface: diary, Add food (search, Recent, scan, label entry, quick add), the amount sheet with raw/cooked yield factors, batch recipes with pot weight, copying and day templates, saved meals, the weekly report, goals (kcal and macros only), reminders, lite mode, offline-only mode with downloadable food databases, CSV export and backup, the crash report viewer, and the end-to-end encrypted coach/student features. There is no web version.

**Relation to UX-FOUNDATION.** UX-FOUNDATION (UXF) is the design spec: it says *what* the app does and *why*. This file turns that into checks an auditor can repeat. Rules tagged **PD** restate a UXF decision and name its section, so a failure means the build deviates from the agreed design. Rules tagged **STD** come from platform, accessibility or research sources that UXF assumes but rarely spells out as checks. This rulebook adds a few rules UXF does not have, tagged **REC**, and lists them in §3 whenever they touch a UXF decision. It never silently overrides UXF: every disagreement is listed in §3.

**Tags**

| Tag | Meaning |
|---|---|
| **STD** | Industry or platform standard: Android quality guidelines, WCAG 2.2, NN/g or Baymard research, data-visualization research. |
| **PD** | Product decision recorded in UX-FOUNDATION; the section is named in Sources. |
| **LAW** | Law or store policy: Google Play policy, US state privacy law, FTC. |
| **REC** | This rulebook's own recommendation, made where sources or UXF leave a gap. Treat it as a proposal to accept or reject. |
| **UNVERIFIED** | A claim not confirmed in a primary source. The rule's text says exactly which part is unverified. |
| † | A source read during the UXF research but not re-read for this rulebook. |
| [S] | A source seen only as a search snippet; the page itself could not be read. |

Combined tags (for example **STD + PD**) mean UXF made a decision that matches an existing standard.

### 1.2 How to use it in an audit

1. **Pick the build and devices.** Use a release build with R8 enabled and a fresh install unless a rule says otherwise. The device matrix below is the minimum.
2. **Walk screen by screen.** The appendix (§4) lists every rule ID by screen, with a one-line check. Use it as the working checklist, then open the full rule when something looks wrong.
3. **Run the cross-cutting sweeps once per build.** These are the rules on the 'All screens' row of the appendix, run in six configurations:
   - 200 % font
   - dark theme
   - TalkBack
   - Russian
   - offline-only mode
   - traffic capture
4. **Record every failure as a finding** (format in §1.4). Record passes only for Blocker rules (as evidence).
5. **Escalate what you can't judge.** Rules tagged REC, and items in §3, need a product owner's decision rather than a bug fix.

**Device and configuration matrix**

| Dimension | Values |
|---|---|
| Window size | 360 dp compact phone; ~412 dp phone; foldable (folded and unfolded, 1:1 / 4:3); 10" tablet landscape (≥840 dp) |
| Android | newest release (16) and the oldest supported (at least 13 for the notification permission flow) |
| Navigation mode | gesture and 3-button |
| Theme | light, dark; dynamic colour on and off |
| Text | default; font 200 % + largest display size |
| Assistive tech | TalkBack; Switch Access; hardware keyboard and mouse |
| Locale | en-US (12 h), en-US (24 h), ru-RU; region US + app Russian; Regional preferences: first day of week |
| Network | online; airplane mode; offline-only mode; throttled; server blocked by proxy |

**Useful commands**

```sh
adb shell settings put system font_scale 2.0            # 200 % font (reset: 1.0)
adb shell cmd uimode night yes|no                       # dark/light theme
adb shell settings put global animator_duration_scale 0 # remove animations
adb shell uiautomator dump /sdcard/u.xml && adb pull /sdcard/u.xml   # bounds, content-desc, clickable
adb shell am start -S -W <pkg>/<launcher activity>      # cold start TotalTime
adb shell dumpsys gfxinfo <pkg>                         # janky / frozen frames
adb shell am kill <pkg>                                 # process death (app in background)
adb shell dumpsys alarm | grep <pkg>                    # reminder alarms
adb shell bmgr backupnow <pkg>                          # Auto Backup run
adb logcat --pid=$(adb shell pidof <pkg>)               # personal data in logs
```

Capture network traffic with PCAPdroid on the device, or with mitmproxy plus a debug network-security config. For privacy rules the expected result is an exact list of hosts and moments.

### 1.3 Severity scale

Each rule has a default severity. The auditor may raise or lower it for a specific finding and must say why.

| Severity | Definition | Release impact |
|---|---|---|
| **Blocker** | Loses or corrupts user data; breaks a privacy promise or a law/store policy; leaves a user group unable to finish a core flow (accessibility); or harms users in the way the ethics rules exist to prevent. | Must be fixed before release. |
| **Major** | A core task becomes noticeably slower, error-prone or confusing; a platform quality requirement fails; there is a clear accessibility barrier with a workaround. | Fix before release, or ship only with a dated plan the product owner signs off. |
| **Minor** | A secondary flow is affected, an inconsistency, or a single-screen deviation that doesn't block tasks. | Fix in the next releases. |
| **Polish** | Visual or wording refinement. | Backlog. |

### 1.4 How to report a finding

Use one finding per rule per root cause. If one root cause breaks several screens, file one finding and list the screens.

```
Finding:   F-<build>-<nn>
Rule:      ACC-01 (48 dp targets)            Severity: Major (default Blocker; lowered: workaround via row tap)
Screen:    Diary › Lunch row › ✎ icon
Config:    Pixel 7, Android 16, gesture nav, font 200 %, ru-RU, dark
Steps:     1. … 2. … 3. …
Observed:  ✎ target is 32×32 dp (uiautomator bounds [948,1204][1044,1300] at 3.0x density)
Expected:  ≥48×48 dp (pass criterion of ACC-01)
Evidence:  screenshot, screen recording, uiautomator XML, traffic log
Fix hint:  wrap IconButton default size; don't override Modifier.size(32.dp)
```

A finding against a **PD** rule may be resolved by changing UXF instead of the build. Say so in the finding and tag the product owner.

## 2. Rules

Each rule lists its tag, default severity and screen group, followed by the rule itself and **Why**, **Check**, **Pass** and **Sources**. A rule fails if any part of its pass criterion fails.

### 2.1 NAV — Navigation and back (9)

#### NAV-01 · 4 (5) destinations, bar→rail, order fixed

**STD** + **PD** · **Major** · All screens

**Rule.** Show the top-level destinations Diary, Recipes, Report, More (plus Students only while coach mode is on) in a navigation bar on compact windows and a navigation rail on medium/expanded windows, never both.

- **Why:** Android recommends 3–5 same-level destinations; the bar becomes a rail on large screens. Our IA fixes the four (five) destinations and has no role switch.
- **Check:** On a phone count bar items; toggle coach mode in More and confirm Students appears/disappears without reordering the others. Resize to ≥600 dp (tablet emulator or unfold) and confirm a rail replaces the bar.
- **Pass:** 4 items (5 with coach mode) in the stated order; rail at medium/expanded width; no drawer; never bar and rail together.
- **Sources:** [Layout and navigation patterns†](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-and-nav-patterns); [Build adaptive navigation†](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation); UX-FOUNDATION §2.2

#### NAV-02 · Back works everywhere, no dead or exiting back

**STD** · **Blocker** · All screens

**Rule.** Make system Back (3-button and gesture) work on every screen, sheet, dialog and the scanner, returning to the previous screen or Diary, with no custom on-screen back prompts replacing it.

- **Why:** Core app quality requires standard back navigation and gesture navigation support.
- **Check:** With 3-button nav, then gesture nav, open every screen/sheet/dialog and press Back once each.
- **Pass:** Back always closes the top layer or goes one level up; it never does nothing, never exits from a non-root screen, never discards a multi-field form silently.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### NAV-03 · Predictive back preview works; no blanket interceptors

**STD** · **Major** · All screens

**Rule.** Support predictive back: opt in, keep back callbacks disabled unless they must intercept, and let sheets and search use the Material predictive animations.

- **Why:** Predictive back is on by default for apps targeting API 36; an always-enabled callback breaks the system preview and back-to-home animation.
- **Check:** Android 15/16, gesture nav: slowly drag back on Add food, amount sheet, search, scanner; release before the threshold. In code, look for `BackHandler(enabled = true)` or `OnBackPressedCallback(true)` at screen roots.
- **Pass:** Preview shows the real destination; cancelling restores the screen unchanged; no unconditional back interceptors.
- **Sources:** [Predictive back design](https://developer.android.com/design/ui/mobile/guides/patterns/predictive-back); [Predictive back setup (Compose)†](https://developer.android.com/develop/ui/compose/system/predictive-back-setup); [Android 16 behaviour changes†](https://developer.android.com/about/versions/16/behavior-changes-16)

#### NAV-04 · No input loss on back/rotate/kill

**STD** · **Blocker** · All screens

**Rule.** Never lose typed input or unsaved edits on back, rotation, app switch or process death; multi-field forms (recipe builder, label entry, goals, plan editor) either keep the draft or ask before discarding.

- **Why:** Core quality requires preventing accidental data loss due to back navigation and state changes; adaptive quality requires typed text to survive configuration changes.
- **Check:** Type in the amount sheet, label form and recipe builder; rotate; switch apps; press Home then `adb shell am kill <pkg>` and relaunch; press Back mid-form.
- **Pass:** Typed values survive rotation and app switch; after process death the draft returns or the form was saved; Back on a dirty multi-field form shows 'Discard changes?' with specific buttons.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3)

#### NAV-05 · Short gap restores; after midnight opens today

**STD** + **PD** · **Major** · Diary

**Rule.** On relaunch after minutes restore the exact previous screen; after a longer gap, or after midnight in the diary time zone, open on Diary showing today.

- **Why:** Core quality: restore state for short gaps; for longer gaps a sensible start is acceptable. A diary that reopens on yesterday logs food to the wrong day.
- **Check:** Use the app at 23:55, background it, return at 00:05 (set device clock or diary zone). Separately background for 2 minutes and return.
- **Pass:** After minutes: same screen and scroll. After midnight: Diary on the new today, with meals preselected for the new time.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); UX-FOUNDATION §3.1

#### NAV-06 · One 'Add food' FAB, scan in top bar, sheet over full-screen add

**PD** · **Major** · Diary

**Rule.** Give the Diary exactly one extended FAB, 'Add food', plus a scan action in the top bar; make Add food a full screen on phones with the amount editor as a modal bottom sheet over it.

- **Why:** One FAB per screen for the main action; a scan icon keeps a barcode log out of search; the add screen holds search, tabs and a keyboard, which a sheet cannot.
- **Check:** Inspect Diary on a phone; open Add food and tap a result.
- **Pass:** One labelled FAB; scan icon in top bar; Add food full screen; amount editor is a bottom sheet that opens fully expanded.
- **Sources:** [Layout and navigation patterns†](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-and-nav-patterns); UX-FOUNDATION §2.2; UX-FOUNDATION §4.5

#### NAV-07 · A horizontal swipe changes the day and nothing else; delete is a button

**PD (owner decision, 24 Dec 2026; replaces the S5-03 wording)** · **Major** · Diary

**Rule.** A horizontal swipe on the day content changes the day wherever it starts: on a food row, on the row's delete button, on a meal title, on the summary card, on the week strip or on empty space. No swipe deletes anything: there is no swipe-to-delete on any list of entries (the day, a day template, a student's day). An entry is deleted with the trash icon button at the end of its row (48 dp target, named "Delete <food name>" for TalkBack): one tap, deleted at once, an Undo snackbar, no confirmation. Several entries are deleted through multi-select: a long press on an entry or "Select" in the day's menu turns on selection mode (check boxes; the top bar reads "3 selected" and has "Delete", plus "Copy to…", "Move to…", "Save as meal" and "Save as template"); "Delete" removes all selected at once with one Undo for all; Back or ✕ leaves selection mode. No horizontal gesture starts inside sheets or the system gesture insets.

- **Why:** One gesture has one meaning: the swipe belongs to the day, so a habitual or slightly diagonal swipe can never delete food. A visible button needs no discovery and works the same with TalkBack, Switch Access and a mouse. The screen edge belongs to system back.
- **Check:** Swipe left and right starting on a food row, on its trash button, on a meal title and on empty space; start a swipe at the very screen edge (gesture nav). Tap a trash button, then Undo. Long-press an entry, tick two more, Delete, Undo. Day menu → Select, tick two, ✕; again, then Back. Repeat delete and multi-select with TalkBack only, and in Russian at 200 % font.
- **Pass:** Every swipe on the day content changes the day by one and deletes nothing; the edge swipe triggers system back. The trash button is 48 dp, announces "Delete <food name>", deletes without a question, and Undo restores the entry exactly. Selection mode shows the count; Delete removes all selected and one Undo restores them all; Back and ✕ leave the mode and change nothing. All of it can be done with TalkBack alone.
- **Sources:** Owner decision of 24 Dec 2026 (replaces the S5-03 decision; UX-FOUNDATION §3.1); [Edge-to-edge design](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)

#### NAV-08 · Tap alternative to every swipe/long-press/drag

**STD** · **Blocker** · All screens

**Rule.** Give every gesture-only action a visible single-tap alternative: ‹ › buttons and calendar for days, a 'Select' menu item for multi-select, 'Move up/down' for any drag reorder.

- **Why:** WCAG 2.2 requires a single-pointer alternative to dragging; TalkBack consumes one-finger swipes.
- **Check:** Without swiping, long-pressing or dragging, change the day, select two entries, and reorder plan items / recipe ingredients.
- **Pass:** All three possible with taps only.
- **Sources:** [WCAG 2.2 SC 2.5.7 Dragging movements (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html); UX-FOUNDATION §3.1

#### NAV-09 · More rows show live state

**PD** · **Minor** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Show each More row's current state as supporting text (e.g. 'Goals 2,000 kcal · 140/70/200', 'Coach and sharing · Not connected', 'Backup · Automatic · this phone only', 'Privacy · Everything stays on this phone').

- **Why:** The privacy and backup posture should be visible without opening anything.
- **Check:** Open More in a fresh install, then after enabling backup copy and coach mode.
- **Pass:** Every row shows a state that matches reality in both cases.
- **Sources:** UX-FOUNDATION §3.12

### 2.2 LAY — Layout, edge-to-edge and adaptive (10)

#### LAY-01 · Edge-to-edge without overlaps

**STD** · **Blocker** · All screens

**Rule.** Draw edge-to-edge without hiding any text, tap target or last list row behind the status bar, navigation bar, display cutout, IME, FAB or snackbar.

- **Why:** Edge-to-edge is enforced from targetSdk 35; content must react to insets.
- **Check:** Device or emulator with a cutout, 3-button nav and gesture nav, portrait and landscape: scroll each list to the end; open the keyboard in each form.
- **Pass:** Last row fully visible and tappable above nav bar and FAB; nothing critical under the cutout; focused field visible above the IME.
- **Sources:** [Compose system bars](https://developer.android.com/develop/ui/compose/system/system-bars); [Edge-to-edge design](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)

#### LAY-02 · Correct bar scrims/protection

**STD** · **Minor** · All screens

**Rule.** Keep the gesture navigation bar transparent, use a translucent scrim only for 3-button navigation, give the status bar protection when content scrolls under it, and never stack two protections.

- **Why:** Android's edge-to-edge guidance prescribes these system bar treatments.
- **Check:** Scroll Diary and Add food under each bar in both nav modes and both themes.
- **Pass:** No opaque band over gesture nav; status icons legible over scrolled content; no doubled gradient.
- **Sources:** [Edge-to-edge design](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)

#### LAY-03 · Nav bar stays visible on scroll

**STD** · **Minor** · All screens

**Rule.** Keep the navigation bar visible while scrolling and let the top app bar collapse or gain protection.

- **Why:** Android notes NavigationBar has no scroll behaviour and should stay visible; top bars should collapse.
- **Check:** Scroll a long Diary day and the Recipes list.
- **Pass:** Navigation bar stays; top bar collapses or tints consistently.
- **Sources:** [Edge-to-edge design](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)

#### LAY-04 · No letterboxing or orientation lock

**STD** · **Major** · All screens

**Rule.** Fill the window in every orientation, fold state, split-screen and desktop window without letterboxing or orientation locks.

- **Why:** Adaptive Tier 3 requires no letterboxing; Android 16 ignores orientation locks on ≥600 dp displays; WCAG 1.3.4 forbids orientation restriction.
- **Check:** Tablet (1280×800 dp) and 1:1 / 4:3 foldable emulators: rotate, fold/unfold, enter split-screen, resize a desktop window. Check manifest for `screenOrientation`.
- **Pass:** No black bars or compatibility mode; all features reachable in every state; no orientation lock.
- **Sources:** [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Android 16 behaviour changes†](https://developer.android.com/about/versions/16/behavior-changes-16); [WCAG 2.2 SC 1.3.4 Orientation (AA)](https://www.w3.org/TR/WCAG22/#orientation)

#### LAY-05 · State survives config changes

**STD** · **Blocker** · All screens

**Rule.** Preserve scroll position, typed text, open sheet and selection through rotation, fold/unfold, window resize and combinations of these.

- **Why:** Adaptive Tier 3 Config_Changes and Config_Combinations.
- **Check:** On each scrollable screen and form: scroll/type, then rotate → resize → fold in sequence.
- **Pass:** Same scroll position, same text, same sheet open after every combination.
- **Sources:** [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3)

#### LAY-06 · List-detail / two panes at expanded width

**PD** · **Minor** · Coach screens

**Rule.** At expanded width (≥840 dp) use list-detail for Students and a second pane for Add food beside the Diary; below that show one pane at a time, keeping state on resize (coach tablet layouts are P3; until then the phone layout must still fill the window).

- **Why:** Canonical layouts and our IA; one-pane-on-a-tablet is acceptable only for the MVP tier.
- **Check:** Tablet landscape: open Students and Diary; resize to compact and back.
- **Pass:** Correct pane count per width class for the shipped tier; selection and scroll kept across resize.
- **Sources:** [Canonical layouts†](https://developer.android.com/develop/ui/compose/layouts/adaptive/canonical-layouts); UX-FOUNDATION §2.2; UX-FOUNDATION §3.8

#### LAY-07 · 45–75 char lines; sheets ≤640 dp

**STD** · **Minor** · All screens

**Rule.** Cap text line length at 45–75 characters and sheet width at 640 dp on wide windows.

- **Why:** Core quality Line_Length; Material sheets max width.
- **Check:** Tablet landscape: open Privacy text, About and the amount sheet.
- **Pass:** Paragraph lines ≤75 characters; sheets ≤640 dp and centred.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); UX-FOUNDATION §4.5

#### LAY-08 · Forms work in split-screen with IME

**STD** · **Major** · All screens

**Rule.** Keep every form usable in the smallest window: in split-screen at 1/3 height with the keyboard open, the focused field and the primary action must be reachable by scrolling.

- **Why:** Multi-window must be fully functional; NN/g asks that the field stays visible with the keyboard open.
- **Check:** Landscape split-screen, app in the smaller part: open the amount sheet, label entry and goals; type.
- **Pass:** Focused field visible; 'Log'/'Save' reachable without closing the keyboard by force.
- **Sources:** [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3); [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); [WCAG 2.2 SC 2.4.11 Focus not obscured (AA)](https://www.w3.org/TR/WCAG22/#focus-not-obscured-minimum)

#### LAY-09 · Hardware keyboard and mouse work

**STD** · **Minor** · All screens

**Rule.** Support hardware keyboard and mouse: every field accepts physical keyboard input, Tab follows logical order, Enter submits the amount sheet, and clicks/scroll work on all controls.

- **Why:** Adaptive Tier 3 Keyboard_Input and Mouse_Trackpad_Basic; WCAG focus order.
- **Check:** Connect a Bluetooth keyboard and mouse (or emulator); log a food using only keyboard; then only mouse.
- **Pass:** Both paths complete; switching keyboards doesn't restart the activity.
- **Sources:** [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3); [WCAG 2.2 SC 2.4.3 Focus order (A)](https://www.w3.org/TR/WCAG22/#focus-order)

#### LAY-10 · Trailing amount ≤⅓ row, wraps at 200 %

**PD** · **Major** · Diary

**Rule.** Let a list row's trailing amount take at most about a third of the row so that at 200 % font it wraps under, instead of squeezing the food name into a column of letters.

- **Why:** Implementation decision from S3-01 after testing large fonts.
- **Check:** Font 200 %, ru-RU, 360 dp wide: view Diary, Recent and results with long names ('Творог 5 %, рассыпчатый').
- **Pass:** Names wrap at word boundaries with ≥ ~8 characters per line; amounts wrap below rather than truncate.
- **Sources:** UX-FOUNDATION Impl. notes S3-01

### 2.3 TYP — Typography and numbers (6)

#### TYP-01 · 200 % font: nothing clipped

**STD** · **Blocker** · All screens

**Rule.** Size all text in sp and avoid fixed-height text containers so nothing is clipped or overlaps at 200 % font size combined with the largest display size.

- **Why:** Android 14 scales fonts non-linearly to 200 %; WCAG 1.4.4 requires 200 % without loss of content.
- **Check:** `adb shell settings put system font_scale 2.0`, Display size = largest; walk every screen in en-US and ru-RU.
- **Pass:** No clipped, overlapped or cut-off text; ellipsis only on food names whose full name is one tap away.
- **Sources:** [Android 14 features (font scaling, regional prefs)](https://developer.android.com/about/versions/14/features); [WCAG 2.2 SC 1.4.4 Resize text (AA)](https://www.w3.org/TR/WCAG22/#resize-text); [W3C WCAG2Mobile draft note (2025)](https://www.w3.org/TR/wcag2mobile-22/)

#### TYP-02 · No sp padding; sp line heights

**STD** · **Minor** · All screens

**Rule.** Don't use sp for padding or heights, and set line heights in sp.

- **Why:** With non-linear scaling, sp dimensions are not proportional; dp line heights cramp scaled text.
- **Check:** Code: grep `.sp` inside `padding`, `height`, `size` modifiers; check TextStyle lineHeight units.
- **Pass:** No sp in layout dimensions; lineHeight in sp/em.
- **Sources:** [Android 14 features (font scaling, regional prefs)](https://developer.android.com/about/versions/14/features)

#### TYP-03 · Tabular, right-aligned numbers

**PD** · **Major** · All screens

**Rule.** Render numbers that line up in columns (amounts, kcal, macros, plan totals, report figures) with tabular figures and right alignment.

- **Why:** Proportional digits make 1,111 and 888 misalign and harder to compare.
- **Check:** Diary day with entries of 1,111 kcal and 888 kcal; plan editor totals. Code: `fontFeatureSettings = "tnum"` on numeric styles.
- **Pass:** Digits align vertically in every numeric column.
- **Sources:** UX-FOUNDATION §4.2; [TextStyle fontFeatureSettings†](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/TextStyle)

#### TYP-04 · Decided type roles

**PD** · **Polish** · All screens

**Rule.** Use the decided type roles: day kcal headlineMedium, screen titles titleLarge, meal headers titleMedium, rows bodyLarge, amounts bodyMedium, hints bodySmall, chips/buttons labelLarge (about nine of the 15 styles).

- **Why:** Consistent hierarchy; Android notes products rarely need all 15 styles.
- **Check:** Layout Inspector on Diary, Add food, amount sheet; count distinct text styles in theme usage.
- **Pass:** Roles match; ≤ ~9 styles in use.
- **Sources:** UX-FOUNDATION §4.2; [Material 3 in Compose (type scale)†](https://developer.android.com/develop/ui/compose/designsystems/material3)

#### TYP-05 · Inter everywhere, no fallback glyphs

**PD** · **Minor** · All screens

**Rule.** Render all Latin and Cyrillic text in the bundled Inter (Regular/Medium/SemiBold) with no fallback-font glyphs.

- **Why:** Decided in Revision 2 for tabular figures and Cyrillic consistency.
- **Check:** ru-RU: inspect headings, numbers and «ё», «№»; compare glyph shapes with English screens.
- **Pass:** One typeface throughout; no mixed-font glyphs.
- **Sources:** UX-FOUNDATION §4.2

#### TYP-06 · No float artefacts; sane precision

**REC** · **Minor** · All screens

**Rule.** Show amounts with stable, meaningful precision: kcal as integers, grams without float artefacts (no '69.99999 g'), one decimal only where it carries meaning (macros under 10 g, oz).

- **Why:** Raw float output looks broken and undermines trust in the maths (portions of a pot, oz conversion).
- **Check:** Log ⅓ of a 2,340 g pot, 70 g dry rice as cooked, and 2.5 oz; view diary, sheet, export.
- **Pass:** No more than one decimal in UI for g/oz/macros, none for kcal; export may keep more precision.
- **Sources:** UX-FOUNDATION §3.3 (rule is this rulebook's; UNVERIFIED as a product decision)

### 2.4 COL — Colour and theming (7)

#### COL-01 · Text contrast 4.5:1 both themes

**STD** · **Blocker** · All screens

**Rule.** Keep text contrast at ≥4.5:1 (≥3:1 for large text) in light and dark themes, including hints, placeholders that carry information, chip labels and text over the camera view.

- **Why:** Core quality Visual_Contrast and WCAG 1.4.3.
- **Check:** Run Accessibility Scanner on every screen in both themes (`adb shell cmd uimode night yes|no`); spot-check with a colour picker; scanner overlay over a bright and a dark scene.
- **Pass:** No text pair below threshold; camera overlay text sits on a scrim.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [WCAG 2.2 SC 1.4.3 Contrast (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)

#### COL-02 · Graphics/state contrast 3:1

**STD** · **Major** · All screens

**Rule.** Keep non-text elements needed to read state (bar fill vs track, goal mark, focus ring, switch/segment state, chart bars, macro colours) at ≥3:1 against adjacent colours in both themes.

- **Why:** WCAG 1.4.11.
- **Check:** Colour-pick the calorie bar fill vs track and goal mark, macro bars, week-strip selection and toggles in both themes.
- **Pass:** All ≥3:1.
- **Sources:** [WCAG 2.2 SC 1.4.11 Non-text contrast (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast); UX-FOUNDATION §4.3

#### COL-03 · Colour never the only cue

**STD** · **Blocker** · All screens

**Rule.** Never let colour alone carry meaning: macros have names next to bars, flags have icon + text, errors have text, selected segments have a check or label change, state chips use words.

- **Why:** WCAG 1.4.1; Android warns red/green patterns fail for colour-blind users.
- **Check:** Developer options › Simulate colour space › Monochromacy, then Deuteranomaly; review Diary, Report, Students, forms with errors.
- **Pass:** Every state still distinguishable in grayscale.
- **Sources:** [WCAG 2.2 SC 1.4.1 Use of colour (A)†](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html); [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles); [Android colour guide†](https://developer.android.com/design/ui/mobile/guides/styles/color)

#### COL-04 · Full light/dark via roles

**STD** · **Major** · All screens

**Rule.** Support light and dark theme on every surface (charts, sheets, scanner overlay, crash-report viewer, dialogs) using colour roles, never hard-coded colours.

- **Why:** Core quality Theme_Support; Material colour roles.
- **Check:** Toggle system dark mode on each screen; code: grep `Color(0x` outside the theme package.
- **Pass:** No white flashes or unreadable surfaces; hard-coded colours only in theme definitions and the fixed macro palette.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Android colour guide†](https://developer.android.com/design/ui/mobile/guides/styles/color)

#### COL-05 · Static default; dynamic optional; macros fixed

**PD** · **Minor** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Use the static brand scheme by default and offer dynamic (wallpaper) colour as a setting on Android 12+, keeping macro data colours fixed under dynamic colour.

- **Why:** Predictable data colours; Android recommends a static fallback scheme.
- **Check:** Enable 'Wallpaper colours' with two different wallpapers; compare macro bars.
- **Pass:** Default is static; macro colours unchanged under dynamic colour.
- **Sources:** UX-FOUNDATION §4.1; [Android colour guide†](https://developer.android.com/design/ui/mobile/guides/styles/color)

#### COL-06 · Error colour never marks food/intake

**PD** · **Blocker** · All screens

**Rule.** Use the error colour role only for invalid input, failed operations and failed restores; never for food, totals, over-goal or students' intake.

- **Why:** Red on intake reads as judgement and harmed participants in ED research; error is the only built-in semantic colour.
- **Check:** Exceed the kcal goal by 1 and by 1,000; view Diary, Report, coach student row.
- **Pass:** No error-coloured element appears for intake in any state.
- **Sources:** UX-FOUNDATION §4.1; UX-FOUNDATION §4.3; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### COL-07 · Fixed, labelled macro palette

**PD** · **Minor** · All screens

**Rule.** Use the fixed macro palette (protein #7570B3, fat #D95F02, carbs #1B9E77, or a validated replacement ≥3:1 on both surfaces) and show macro colours only next to the macro's name.

- **Why:** ColorBrewer Dark2 values passed 3:1 on white and the dark surface by UXF's calculation; recheck on final surfaces.
- **Check:** Colour-pick macro bars on the final light and dark surfaces; check that every coloured mark has its name beside it.
- **Pass:** ≥3:1 on both; no unlabelled macro colour.
- **Sources:** UX-FOUNDATION §4.3

### 2.5 CMP — Components and motion (7)

#### CMP-01 · Material components, not look-alikes

**STD** · **Minor** · All screens

**Rule.** Build standard controls with Material 3 components (buttons, chips, tabs, text fields, sheets, dialogs, snackbars) rather than custom look-alikes.

- **Why:** Core quality recommends Material components for consistency; custom controls usually lose semantics.
- **Check:** Layout Inspector / code review for clickable Box/Row imitating buttons or chips.
- **Pass:** Custom controls only where no Material component fits (calorie bar, week strip), and those carry full semantics.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### CMP-02 · One snackbar, one action, above FAB

**STD** + **PD** · **Major** · All screens

**Rule.** Show one snackbar at a time, above the FAB and navigation bar, with a single action (Undo) and short text; never put information the user must read only in a snackbar.

- **Why:** Snackbars disappear after a few seconds; Material places them above FAB/nav bar.
- **Check:** Log twice quickly; log with the FAB visible; check placement and queueing.
- **Pass:** Second snackbar replaces/queues; never covers the FAB or nav bar; max one action.
- **Sources:** [Compose snackbar](https://developer.android.com/develop/ui/compose/components/snackbar); UX-FOUNDATION §4.5

#### CMP-03 · Dialogs: specific labels, stated consequence

**STD** · **Major** · All screens

**Rule.** Use dialogs only for blocking decisions and label buttons with the outcome ('Delete 3 entries' / 'Keep'), naming the object and consequence, never 'Yes/No' or 'Are you sure?'.

- **Why:** NN/g: generic confirmations get clicked by reflex; specific labels explain the choice.
- **Check:** Trigger each dialog (discard draft, restore, remove student, turn off coach mode, finish/discard recipe).
- **Pass:** Every dialog names the object, the consequence, and uses verb labels.
- **Sources:** [NN/g: Confirmation dialogs](https://www.nngroup.com/articles/confirmation-dialog/)

#### CMP-04 · Tabs scroll, labels never truncated

**STD** · **Major** · Add food / search

**Rule.** Make secondary tabs (Recent, Frequent, Recipes, Meals; Recipes area tabs) scroll horizontally when labels don't fit, never truncating or shrinking labels.

- **Why:** Russian labels and 200 % font overflow fixed tabs.
- **Check:** ru-RU + 200 % font, 360 dp: open Add food and Recipes.
- **Pass:** Tabs scroll; labels complete.
- **Sources:** UX-FOUNDATION §5.6; [W3C: text size in translation†](https://www.w3.org/International/articles/article-text-size)

#### CMP-05 · Standard motion, no celebrations

**PD** · **Minor** · All screens

**Rule.** Use the standard motion scheme with default shapes; no shape morphing, wavy progress, confetti or celebration animations.

- **Why:** Expressive motion is for hero moments; Google's own research warns it isn't for every app and that usability can suffer; celebrations reward restriction.
- **Check:** Log, reach a goal, finish a recipe; observe animations. Code: `MotionScheme.expressive()` usage.
- **Pass:** Only standard transitions; no celebratory effects anywhere.
- **Sources:** UX-FOUNDATION §4.4; [MotionScheme source†](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt); [Google Design: Expressive Material research](https://design.google/library/expressive-material-design-google-research)

#### CMP-06 · Works with animations off

**STD** · **Major** · All screens

**Rule.** Keep every state change visible and every flow working with 'Remove animations' on, and pause or avoid any auto-moving content longer than 5 seconds.

- **Why:** Users with vestibular disorders disable animations; WCAG 2.2.2 (A) covers auto-moving content, 2.3.3 (AAA) motion from interaction.
- **Check:** `adb shell settings put global animator_duration_scale 0`; log, swipe days, open sheets, scan.
- **Pass:** No stuck transitions, invisible state changes or auto-moving carousels.
- **Sources:** UX-FOUNDATION §4.4; [WCAG 2.2 SC 2.2.2 Pause, stop, hide (A)](https://www.w3.org/TR/WCAG22/#pause-stop-hide); [WCAG 2.2 SC 2.3.3 Animation from interactions (AAA)](https://www.w3.org/TR/WCAG22/#animation-from-interactions)

#### CMP-07 · System Sharesheet for sharing

**STD** · **Minor** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Share CSV exports, crash reports and invite links through the Android Sharesheet.

- **Why:** Core quality System_Sharesheet.
- **Check:** Export CSV, share a crash report, share an invite link.
- **Pass:** System Sharesheet appears every time.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

### 2.6 FRM — Forms and input (12)

#### FRM-01 · Persistent labels + units

**STD** · **Blocker** · All screens

**Rule.** Give every input a persistent visible label (not placeholder-only) and show its unit beside the field.

- **Why:** Placeholders vanish on typing; WCAG 3.3.2 requires labels; NN/g puts labels above fields.
- **Check:** Type into each field and check what remains visible; `uiautomator dump` for hint vs label.
- **Pass:** Label and unit visible while and after typing in every field.
- **Sources:** [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); [WCAG 2.2 SC 3.3.2 Labels or instructions (A)](https://www.w3.org/TR/WCAG22/#labels-or-instructions); [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles)

#### FRM-02 · Numeric keyboards for numbers

**STD** · **Major** · Amount sheet

**Rule.** Open the decimal keyboard for amounts, factors and label values and the number keyboard for integer kcal; never a text keyboard for numbers.

- **Why:** Correct keyboard type is a basic mobile-input requirement.
- **Check:** Tap every numeric field (amount, scale reading, pot tare, factor, label values, goals, quick add).
- **Pass:** Numeric keypad every time; decimal key present where decimals are valid.
- **Sources:** [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); [Compose KeyboardType†](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/input/KeyboardType)

#### FRM-03 · Both decimal separators accepted

**PD** · **Blocker** · Amount sheet

**Rule.** Accept both ',' and '.' as decimal separator in either language and tolerate the locale's grouping (no-break space, comma).

- **Why:** Some keyboards show only one separator; users type what their region uses.
- **Check:** en-US: type '70,5'; ru-RU: type '70.5'; ru-RU: type '1 240'.
- **Pass:** 70.5 g / 70,5 г accepted in both; 1240 parsed correctly; no error.
- **Sources:** UX-FOUNDATION §3.3; UX-FOUNDATION §5.6; [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/)

#### FRM-04 · Amount preselected, typing replaces

**PD** · **Major** · Amount sheet

**Rule.** Open the amount sheet with the amount field focused and its value selected, so typing replaces it.

- **Why:** Saves a delete action on every non-default amount.
- **Check:** Open the sheet from Recent, from search and from a scan; type '1'.
- **Pass:** Value becomes '1', not '601'; keyboard already up.
- **Sources:** UX-FOUNDATION §3.3

#### FRM-05 · Type exact values; no sliders

**STD** · **Major** · Amount sheet

**Rule.** Let users type exact values; use steppers only for small counts such as label servings (±½), never sliders or steppers for grams, kcal or goals.

- **Why:** NN/g: steppers don't suit large adjustments; sliders are wrong whenever the exact value matters.
- **Check:** Inspect amount, goals, recipe and plan editors.
- **Pass:** No slider or stepper for gram/kcal values.
- **Sources:** [NN/g: Steppers†](https://www.nngroup.com/articles/input-steppers/); [NN/g: Sliders†](https://www.nngroup.com/articles/gui-slider-controls/); UX-FOUNDATION §3.3

#### FRM-06 · Inline, textual, fixable errors

**STD** · **Major** · All screens

**Rule.** Validate inline beside the field, in text, after the field loses focus or on submit (not on each keystroke), with a fix ('Enter a number, for example 150').

- **Why:** WCAG 3.3.1/3.3.3; NN/g error guidelines.
- **Check:** Enter letters, a negative, '0', an empty value in amount, factor and pot fields.
- **Pass:** Error text appears next to the field, names the fix, doesn't flash while typing a valid partial value like '0.'.
- **Sources:** [WCAG 2.2 SC 3.3.1 Error identification (A)](https://www.w3.org/TR/WCAG22/#error-identification); [WCAG 2.2 SC 3.3.3 Error suggestion (AA)](https://www.w3.org/TR/WCAG22/#error-suggestion); [NN/g: Error-message guidelines†](https://www.nngroup.com/articles/error-message-guidelines/); UX-FOUNDATION §5.3

#### FRM-07 · Errors keep input

**STD** · **Major** · All screens

**Rule.** Keep the user's input when showing an error; never clear a field because it failed validation.

- **Why:** NN/g: let users fix the original input.
- **Check:** Trigger each validation error, including a wrong recovery-phrase word.
- **Pass:** Entered text remains editable after the error.
- **Sources:** [NN/g: Error-message guidelines†](https://www.nngroup.com/articles/error-message-guidelines/); UX-FOUNDATION §5.3

#### FRM-08 · Warn on implausible, block impossible

**PD** · **Major** · Scanner and label entry

**Rule.** Warn without blocking where the user may be right (label Atwater mismatch, implausible database values) and block only impossible values (negative amounts, factor outside 0.2–5, scale reading ≤ pot tare).

- **Why:** US label rounding makes small mismatches normal; hard blocks force bad data.
- **Check:** Enter label values that sum 15 % off; enter factor 6; enter scale 1,000 g with a 1,240 g pot.
- **Pass:** Mismatch shows a warning and 'Save' still works; factor 6 and the pot case are blocked with the range/tare shown.
- **Sources:** UX-FOUNDATION §3.4; UX-FOUNDATION §3.5; [21 CFR 101.9 (US label)†](https://www.law.cornell.edu/cfr/text/21/101.9)

#### FRM-09 · Paste allowed everywhere

**STD** · **Major** · All screens

**Rule.** Allow paste and autofill in every field, including the recovery-phrase entry and label values.

- **Why:** NN/g lists copy/paste; WCAG 3.3.8 treats paste-blocking as a failure for authentication-like entry.
- **Check:** Long-press each field and paste; try a password manager on the recovery phrase.
- **Pass:** Paste works everywhere; phrase accepts pasted words.
- **Sources:** [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); [WCAG 2.2 SC 3.3.8 Accessible authentication (AA)](https://www.w3.org/WAI/WCAG22/Understanding/accessible-authentication-minimum.html)

#### FRM-10 · No redundant entry

**STD** · **Major** · All screens

**Rule.** Never ask again for information the app already has: carry meal and date from context, prefill serving from the scanned product, copy ingredients and pot on 'Cook again'.

- **Why:** WCAG 3.3.7 Redundant entry; NN/g good defaults.
- **Check:** Add from Lunch '+' → meal preselected; scan not-found → label form gets the barcode; 'Cook again' → ingredients and pot copied.
- **Pass:** No re-entry of known values in these flows.
- **Sources:** [WCAG 2.2 SC 3.3.7 Redundant entry (A)](https://www.w3.org/TR/WCAG22/#redundant-entry); [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); UX-FOUNDATION §3.5

#### FRM-11 · Label form mirrors the printed label

**PD** · **Major** · Scanner and label entry

**Rule.** Order label-entry fields like the label being read (US: Calories, Fat, Carbs, Protein per serving; EAEU/RU: белки, жиры, углеводы per 100 g), accept serving text like '1/4 cup (40g)' or '8 fl oz', and use the label's own word ('Calories') on that form.

- **Why:** Copying values in the printed order prevents transposition errors.
- **Check:** Open Add from label in en-US and ru-RU; type serving '1/4 cup (40g)'.
- **Pass:** Field order and per-serving/per-100 g default match locale; serving parsed to 40 g.
- **Sources:** UX-FOUNDATION §3.4; [21 CFR 101.9 (US label)†](https://www.law.cornell.edu/cfr/text/21/101.9)

#### FRM-12 · Goals optional, informational sum, no prefill

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Make every goal field optional (kcal-only is valid), offer grams or percent for macros, show 'Macros add up to N kcal' as information, and never prefill a suggested number.

- **Why:** The app has no body data to compute goals; a mismatch is not an error.
- **Check:** Save kcal only; switch grams↔percent; enter macros summing to a different kcal.
- **Pass:** Saves without errors; the sum line is neutral text; fields start empty with hints.
- **Sources:** UX-FOUNDATION §3.6; UX-FOUNDATION §5.1

### 2.7 SRC — Search and add food (9)

#### SRC-01 · Keyboard closed when Recent has items

**PD** · **Major** · Add food / search

**Rule.** Open Add food on the Recent tab with the search field visible and the keyboard closed when Recent has items, and with the field focused and keyboard up when Recent is empty.

- **Why:** The keyboard hides about half the screen; repeats are the majority of entries after the first days.
- **Check:** Fresh install → open Add food; after five logs → open Add food.
- **Pass:** Keyboard up only when Recent is empty.
- **Sources:** UX-FOUNDATION §3.2

#### SRC-02 · Stay in search, Done (n)

**PD** · **Major** · Add food / search

**Rule.** After an add from results, clear the query and keep the field focused; after an add from Recent keep the keyboard closed; stay on Add food with 'Done (n)' until the user leaves.

- **Why:** Returning to search after each add is the fastest documented pattern (speed mode).
- **Check:** Search and add two foods; add one Recent item; observe the screen and the Done counter.
- **Pass:** Query cleared and focused after a search add; counter increments; screen stays.
- **Sources:** UX-FOUNDATION §3.2; [MacroFactor logging speed index 2025 (vendor)†](https://macrofactor.com/fastest-food-logger-2025/)

#### SRC-03 · Result groups and raw/cooked on page one

**PD** · **Major** · Add food / search

**Rule.** Group results as my recipes and products, then generic foods (raw and cooked variants both on page one), then branded only for a brand word or behind 'Show packaged products'.

- **Why:** Generic USDA foods avoid duplicate crowd entries; raw/cooked pairs must both be visible to choose correctly.
- **Check:** Search 'rice', 'oatmeal', 'chobani'.
- **Pass:** Group order as stated; 'rice' shows dry and cooked on the first screen; branded only for 'chobani'.
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §3.2; [JMIR 2020 MyFitnessPal validation†](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7641788/)

#### SRC-04 · Raw/dry/cooked chip on results

**PD** · **Blocker** · Add food / search

**Rule.** Show a text state chip ('raw', 'dry', 'cooked') on every result that has a preparation state.

- **Why:** Picking the wrong state is the most common raw/cooked error; this product exists to fix it.
- **Check:** Search rice, chicken breast, lentils, pasta in EN and RU.
- **Pass:** Every stateful result shows a worded chip.
- **Sources:** UX-FOUNDATION §3.2; UX-FOUNDATION §7

#### SRC-05 · Informative rows; source on sheet

**PD** · **Minor** · Add food / search

**Rule.** Show on each result row enough to choose without opening it: name, state, kcal per 100 g (or per labelled serving), and a marker for own items; show the data source on the food sheet, not as a 'verified' badge.

- **Why:** Our generic foods are all USDA; the source label does the job of a badge.
- **Check:** Search and inspect rows and the opened sheet.
- **Pass:** Rows carry those fields; the sheet names the source ('USDA SR Legacy', 'Added by you').
- **Sources:** UX-FOUNDATION §3.2

#### SRC-06 · Typo/ё/bilingual tolerant search

**STD** · **Major** · Add food / search

**Rule.** Match typos, case, ё/е and both languages' names regardless of UI language, and offer nearest spellings.

- **Why:** NN/g: tolerate typos and abbreviations; our users type 'творог' in an English UI.
- **Check:** Search 'chiken', 'Ёгурт', 'tvorog', 'творог' in en-US UI.
- **Pass:** Relevant results or 'Did you mean' suggestions for each.
- **Sources:** [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/); UX-FOUNDATION §5.6; [Snowball Russian stemmer (ё/е)†](https://snowballstem.org/algorithms/russian/stemmer.html)

#### SRC-07 · No-results offers scan/label/quick add

**STD** + **PD** · **Major** · Add food / search

**Rule.** Never dead-end on no results: show the query, nearest spellings, and Scan · Add from label · Quick add.

- **Why:** NN/g: empty states give status, a cue and a direct path.
- **Check:** Search 'zzqx'.
- **Pass:** All three actions present and working.
- **Sources:** [NN/g: Empty states](https://www.nngroup.com/articles/empty-state-interface-design/); UX-FOUNDATION §5.2

#### SRC-08 · Local results instant; network non-blocking

**STD** · **Major** · Add food / search

**Rule.** Show local results within about 0.1–1 s of typing and never block them on the network; show inline progress only for the online part when it takes over 1 s.

- **Why:** NN/g response-time limits; local data first.
- **Check:** Type a query on a mid-range device online, then with a throttled network (developer options) and offline.
- **Pass:** Local results appear immediately in all three; online part has its own indicator.
- **Sources:** [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/); [Build an offline-first app](https://developer.android.com/topic/architecture/data-layer/offline-first)

#### SRC-09 · Offline-only search sends nothing

**PD** · **Blocker** · Add food / search

**Rule.** In offline-only mode make no network request from search and say results come from downloaded databases, with a link to Food databases.

- **Why:** Offline-only is a privacy promise; a silent request breaks it.
- **Check:** Enable offline-only; search while capturing traffic (PCAPdroid or a proxy).
- **Pass:** Zero requests; explanatory line visible.
- **Sources:** UX-FOUNDATION §3.12; UX-FOUNDATION Impl. notes

### 2.8 LOG — Logging, amounts and recipes (13)

#### LOG-01 · Row '+' = one-tap repeat

**PD** · **Major** · Add food / search

**Rule.** Let the Recent/Frequent row '+' log the last-used amount in one tap with an Undo snackbar, while tapping the row body opens the amount sheet.

- **Why:** One-tap repeat is the fastest path for the most common entry.
- **Check:** Tap '+' on a Recent row; tap the row body.
- **Pass:** '+' logs exactly the remembered amount and state, snackbar 'Logged · Undo'; body opens the sheet.
- **Sources:** UX-FOUNDATION §3.2

#### LOG-02 · Within action budgets (targets)

**PD** · **Minor** · Add food / search

**Rule.** Keep flows within the action budgets: repeat 2, search-and-log 4 + typing, scan 2 + typing, quick add 3 + typing, dry-weight rice 5 + typing, fix entry 3 + typing, undo 1.

- **Why:** Logging tedium drives abandonment; budgets are design targets (vendor-run evidence), reviewed rather than release-blocking.
- **Check:** Count taps/scans for U1, U3, U5, U7, U10, U14, U15 from the Diary.
- **Pass:** Each within budget; misses are filed for design review.
- **Sources:** UX-FOUNDATION §1.3; [Laing et al. 2014 (logging tedium)†](https://pmc.ncbi.nlm.nih.gov/articles/PMC4422872); [MacroFactor logging speed index 2025 (vendor)†](https://macrofactor.com/fastest-food-logger-2025/)

#### LOG-03 · Meal preselected by time

**PD** · **Major** · Diary

**Rule.** Preselect the meal by local time in the diary time zone (before 10:30 breakfast, 15:00 lunch, 21:00 dinner, otherwise snack), changeable in one tap; a meal's own '+' preselects that meal.

- **Why:** Removes a decision on most logs.
- **Check:** Set device time to 10:29, 10:31, 20:59, 21:01; tap the FAB; tap 'Add to dinner'.
- **Pass:** Meals as stated; chip changes meal in one tap.
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §3.1

#### LOG-04 · Dry/cooked switch with sourced factor

**PD** · **Blocker** · Amount sheet

**Rule.** Show 'I weighed it: raw (dry) | cooked' for foods with a pair or a user factor, open it in the state last used for that food, and show the conversion line plus the factor with its source ('your measurement, Nov 12', 'your factor', 'USDA reference') and Change.

- **Why:** This switch is the product's core promise; an unexplained factor isn't trusted.
- **Check:** Log rice dry 70 g; reopen rice; log chicken (pair); open a food without pair.
- **Pass:** Switch present for pairs, remembered per food, conversion and sourced factor shown; absent where no pair/factor.
- **Sources:** UX-FOUNDATION §3.3; UX-FOUNDATION Impl. notes S3-01

#### LOG-05 · No-factor state and range check

**PD** · **Major** · Amount sheet

**Rule.** For a food with no factor offer 'Enter both weights' and 'Type a factor', rejecting factors outside 0.2–5 with the range shown.

- **Why:** Without this state the switch dead-ends.
- **Check:** Open a paired food with no factor data; type factor 7, then 2.4.
- **Pass:** Both actions offered; 7 rejected with range; 2.4 accepted and labelled 'your factor'.
- **Sources:** UX-FOUNDATION Impl. notes S3-01

#### LOG-06 · Consistent sheet defaults

**PD** · **Major** · Amount sheet

**Rule.** Open the amount sheet the same way from every entry point: Recent/Repeat on what was logged, a typed weight on that weight, a label product on 1 serving, else the last amount, else 100 g.

- **Why:** Predictable defaults make multi-add and repeat safe.
- **Check:** Open the same food via Recent, search 'oatmeal 45g', scan (label product), and a never-logged food.
- **Pass:** Defaults exactly as stated.
- **Sources:** UX-FOUNDATION Impl. notes S3-01

#### LOG-07 · ml for volume; no guessed density

**PD** · **Major** · Amount sheet

**Rule.** Log volume products in ml and offer g/oz only when the serving weight is known; never guess a density.

- **Why:** A guessed density silently corrupts totals.
- **Check:** Scan a drink labelled '1 serving (240 ml)' without weight; then one with weight.
- **Pass:** First offers ml/servings only; second also g/oz.
- **Sources:** UX-FOUNDATION Impl. notes S3-01

#### LOG-08 · Unknown = '–', totals 'at least'

**PD** · **Blocker** · Diary

**Rule.** Never show or sum an unknown nutrient as 0: show '–', mark totals 'at least …' with an info icon listing incomplete entries, and leave the export cell empty; update the nutrient preview live while typing.

- **Why:** Missing values shown as 0 caused systematic underestimates in a validation study.
- **Check:** Log a product missing fat; view sheet preview, day total, report, CSV.
- **Pass:** '–' in sheet, 'at least' on totals with the list, empty CSV cell; preview tracks typing.
- **Sources:** UX-FOUNDATION §3.1; UX-FOUNDATION §3.3; UX-FOUNDATION §7; [JMIR 2020 MyFitnessPal validation†](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7641788/)

#### LOG-09 · Visible pot subtraction, tare check

**PD** · **Major** · Recipes

**Rule.** Show the pot subtraction on the cooked-weight step (scale reading − pot = food), reject a reading at or below the tare with the tare named, and let pots be saved once with their empty weight.

- **Why:** Users otherwise subtract by hand or keep pot weights in a note.
- **Check:** Build a recipe with a 1,240 g pot; enter 1,000 then 3,580.
- **Pass:** 1,000 → inline error naming 1,240 g; 3,580 → '= 2,340 g food' visible.
- **Sources:** UX-FOUNDATION §3.5

#### LOG-10 · Cooking banner; no silent draft loss

**PD** · **Major** · Recipes

**Rule.** Show a 'cooking' banner on Diary and Recipes while a version awaits its cooked weight, and ask 'Finish or discard?' before starting another, never dropping it silently.

- **Why:** Step 3 can happen hours later; the domain currently drops the earlier draft.
- **Check:** Start cooking recipe A; go to Diary; start recipe B.
- **Pass:** Banner visible on both screens; starting B asks first.
- **Sources:** UX-FOUNDATION §3.5

#### LOG-11 · Recipe portion units + cooking named

**PD** · **Major** · Amount sheet

**Rule.** Offer recipe portions as cooked g, part of pot (½, ⅓, ¼, custom) and as-raw g, and name the cooking used ('Pot of Dec 3 · 2,340 g cooked'); report a single-ingredient cook's measured factor ('Saved your rice factor: ×2.7').

- **Why:** Portions from a weighed pot are the core homemade-food flow.
- **Check:** Log a portion of a recipe with two cookings; finish a rice-only recipe.
- **Pass:** All three units; the cooking is named; factor message appears.
- **Sources:** UX-FOUNDATION §3.3; UX-FOUNDATION §3.5

#### LOG-12 · Copy entry/meal/day with Undo

**PD** · **Major** · Diary

**Rule.** Offer copy at entry, meal and day level to any date ('Copy from yesterday', 'Copy to…', saved meals, day templates) as single actions with Undo, keeping source snapshots.

- **Why:** Most foods repeat within days; copy makes repeats one action.
- **Check:** Copy yesterday's breakfast, copy a day to next Monday, apply a saved meal, then Undo each.
- **Pass:** Each is one action with 'Added N · Undo'; undo removes all entries of that action.
- **Sources:** UX-FOUNDATION Impl. notes; UX-FOUNDATION §1.3

#### LOG-13 · Quick add kcal-only

**PD** · **Major** · Add food / search

**Rule.** Make Quick add reachable from Add food and the first-log card, accepting kcal alone with optional macros.

- **Why:** Quick add is the fallback when nothing else fits (U7).
- **Check:** Quick add '350' without macros; '+350 p20' typed in search.
- **Pass:** Both log; macros unknown shown '–'.
- **Sources:** UX-FOUNDATION §1.3; UX-FOUNDATION Impl. notes

### 2.9 FBK — Feedback, undo and confirmation (6)

#### FBK-01 · Undo for reversible, confirm irreversible

**STD** + **PD** · **Major** · Diary

**Rule.** Prefer Undo over confirmation for reversible actions (log, delete, copy, move, saved-meal delete) and confirm only irreversible or wide-impact ones (restore over data, remove student, turn off server features).

- **Why:** NN/g: confirmations for routine actions are ignored; undo reduces anxiety. WCAG 3.3.4 is met by reversibility for data deletion.
- **Check:** Delete an entry; delete via multi-select; restore a backup; remove a student.
- **Pass:** Reversible actions show Undo and no dialog; irreversible ones show a specific confirmation.
- **Sources:** [NN/g: Confirmation dialogs](https://www.nngroup.com/articles/confirmation-dialog/); [WCAG 2.2 SC 3.3.4 Error prevention (AA)](https://www.w3.org/TR/WCAG22/#error-prevention-legal-financial-data); UX-FOUNDATION §3.1

#### FBK-02 · Undo in snackbar + 5 min in sheet

**PD** · **Major** · Diary

**Rule.** Offer 'Undo' in the snackbar after every logging action and keep it available from the entry sheet for 5 minutes, restoring the exact prior state.

- **Why:** Snackbars vanish; the domain allows one undo per action for 5 minutes.
- **Check:** Log, wait for the snackbar to vanish, open the entry within 5 minutes and undo; try at 6 minutes.
- **Pass:** Undo works in both places within 5 min; restored state identical.
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §3.1

#### FBK-03 · Snackbar honours a11y timeout

**STD** · **Major** · All screens

**Rule.** Extend snackbar duration with the accessibility timeout setting and make its action focusable by TalkBack, so Undo is not lost to a time limit.

- **Why:** WCAG 2.2.1 Timing adjustable.
- **Check:** Settings › Accessibility › Time to take action = 2 minutes; log with TalkBack on; navigate to Undo.
- **Pass:** Snackbar stays ≥ the chosen time; Undo reachable and activates.
- **Sources:** [WCAG 2.2 SC 2.2.1 Timing adjustable (A)](https://www.w3.org/TR/WCAG22/#timing-adjustable); UX-FOUNDATION §4.5

#### FBK-04 · Status messages announced

**STD** · **Major** · All screens

**Rule.** Announce status messages (logged, copied, sent, saved, errors) to TalkBack without moving focus.

- **Why:** WCAG 4.1.3 Status messages.
- **Check:** TalkBack on: log from Recent, copy a meal, trigger a save error.
- **Pass:** Each message is spoken; focus stays where it was.
- **Sources:** [WCAG 2.2 SC 4.1.3 Status messages (AA)](https://www.w3.org/TR/WCAG22/#status-messages)

#### FBK-05 · Immediate tap feedback; progress >1 s

**STD** · **Major** · All screens

**Rule.** Give every tap visible feedback within 0.1 s and show progress for any action that takes over 1 s.

- **Why:** NN/g response-time limits.
- **Check:** Tap buttons, rows and chips; trigger export, restore, database download on a slow device.
- **Pass:** Pressed state immediate; progress for operations >1 s.
- **Sources:** [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/)

#### FBK-06 · Bulk actions show count, undo as one

**STD** · **Major** · Diary

**Rule.** State the count in bulk destructive actions ('Delete 3 entries') and make them undoable as one action.

- **Why:** WCAG 3.3.4 for data deletion; NN/g specific labels.
- **Check:** Multi-select 3 entries → Delete → Undo.
- **Pass:** Label shows the count; one Undo restores all three.
- **Sources:** [WCAG 2.2 SC 3.3.4 Error prevention (AA)](https://www.w3.org/TR/WCAG22/#error-prevention-legal-financial-data); [NN/g: Confirmation dialogs](https://www.nngroup.com/articles/confirmation-dialog/)

### 2.10 STA — System states: empty, loading, offline, error, backup (11)

#### STA-01 · Designed empty states everywhere

**STD** + **PD** · **Major** · All screens

**Rule.** Design an empty state for every list that says what the status is, what goes here and offers a direct action (Diary today/past, Recent, Recipes, Saved meals, Cookware, My yields, Report, Students, Templates, search).

- **Why:** NN/g's three jobs of an empty state.
- **Check:** Fresh install: visit every list; also a past empty day.
- **Pass:** Each matches the UXF §5.2 table: status, cue, action.
- **Sources:** [NN/g: Empty states](https://www.nngroup.com/articles/empty-state-interface-design/); UX-FOUNDATION §5.2

#### STA-02 · No offline banner on local screens

**PD** · **Major** · Diary

**Rule.** Show no 'offline' banner on the Diary; show connectivity only where a feature needs the network (online search part, scanner lookup, coach sync).

- **Why:** Offline is the app's normal state; a banner implies something is broken.
- **Check:** Airplane mode: open Diary, Recipes, Report, Add food, scanner.
- **Pass:** No banner on Diary/Recipes/Report; contextual messages only in search/scan/coach.
- **Sources:** UX-FOUNDATION §5.3; [web.dev offline UX†](https://web.dev/articles/offline-ux-design-guidelines)

#### STA-03 · Local data instantly, no spinners

**STD** · **Major** · Diary

**Rule.** Render local data immediately on open without spinners or skeletons.

- **Why:** Offline-first apps present local data immediately; NN/g says no indicator under 1 s.
- **Check:** Cold-start to Diary with 500 entries; switch days rapidly.
- **Pass:** Diary content appears with the first frames; no spinner on local data.
- **Sources:** [Build an offline-first app](https://developer.android.com/topic/architecture/data-layer/offline-first); [NN/g: Skeleton screens](https://www.nngroup.com/articles/skeleton-screens/)

#### STA-04 · Indicator matches duration

**STD** · **Minor** · All screens

**Rule.** Pick loading indicators by expected duration: none under 1 s, skeleton or spinner for 2–10 s, determinate progress with cancel for over 10 s (database download, large export, restore).

- **Why:** NN/g skeleton and response-time guidance.
- **Check:** Throttle network; run a database download, a full export and a restore.
- **Pass:** Long operations show percent/size progress and Cancel.
- **Sources:** [NN/g: Skeleton screens](https://www.nngroup.com/articles/skeleton-screens/); [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/)

#### STA-05 · Network errors: cause + next step

**PD** · **Major** · Scanner and label entry

**Rule.** Name the cause and the way forward in network errors without blame or codes ('Couldn't reach the server. You can add this product from its label now, or try again later.'), with «Не удалось…» and no exclamation marks in Russian.

- **Why:** NN/g error guidelines; Microsoft Russian style.
- **Check:** Scan unknown product offline, in offline-only mode, and with server down (proxy block).
- **Pass:** Three distinct messages, each with label entry and retry/switch actions.
- **Sources:** [NN/g: Error-message guidelines†](https://www.nngroup.com/articles/error-message-guidelines/); [Microsoft Russian style guide†](https://download.microsoft.com/download/c/8/a/c8ab1532-a15d-4f94-96c2-9740bc230757/rus-rus-StyleGuide.pdf); UX-FOUNDATION §5.3

#### STA-06 · Queued sends visible and automatic

**PD** · **Major** · Coach screens

**Rule.** Show queued outbound actions as pending ('Will be sent when you're online') and send them without further action when the network returns.

- **Why:** web.dev offline UX: queue actions and say so.
- **Check:** Airplane mode: send a plan, change sharing level; reconnect.
- **Pass:** Pending label appears, then 'Sent … · received' without user action.
- **Sources:** UX-FOUNDATION §5.3; [web.dev offline UX†](https://web.dev/articles/offline-ux-design-guidelines); [Build an offline-first app](https://developer.android.com/topic/architecture/data-layer/offline-first)

#### STA-07 · Remote data shows its age

**PD** · **Major** · Coach screens

**Rule.** Label data received from another phone with its age ('Last update received Dec 4, 21:10').

- **Why:** Coaches must not mistake old data for today's.
- **Check:** Coach view of a student whose phone has been offline for a day.
- **Pass:** Timestamp visible on day/list views.
- **Sources:** UX-FOUNDATION §3.9

#### STA-08 · Background failures as status, not pop-ups

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Report background failures (off-phone backup copy failed) as persistent status on the More row and in Backup with 'Fix', never as a pop-up or a notification for a recoverable error.

- **Why:** Android: don't notify for errors the app can recover from; pop-ups interrupt.
- **Check:** Point the backup folder to a removed SD card / revoked SAF permission; wait for the daily run.
- **Pass:** More row and Backup show the failure and Fix; no dialog or notification.
- **Sources:** UX-FOUNDATION §3.12; [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications)

#### STA-09 · Restore previews; failure changes nothing

**PD** · **Blocker** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Show the backup's date and entry count before a restore replaces anything, and leave data untouched when a restore fails, saying why.

- **Why:** Restore is the one action that can destroy a diary.
- **Check:** Restore a valid file, then a corrupted file and a file from a newer version.
- **Pass:** Preview with date and count then confirmation; failures change nothing and explain.
- **Sources:** UX-FOUNDATION §6.5; UX-FOUNDATION §5.3

#### STA-10 · Database download: size, progress, cancel

**REC** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** For downloadable food databases show size, source and licence, free storage needed, a Wi-Fi hint, determinate progress with cancel and resume, and keep the app usable during the download.

- **Why:** Long downloads need percent-done and a way to interrupt (NN/g); offline-only mode depends on these databases.
- **Check:** Food databases: start a download on mobile data, cancel, resume, use Diary meanwhile; fill storage.
- **Pass:** All fields shown; cancel/resume work; low-storage message instead of a crash.
- **Sources:** [NN/g: Skeleton screens](https://www.nngroup.com/articles/skeleton-screens/); [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/); UX-FOUNDATION §3.12

#### STA-11 · Crash report: local, user-shared

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** After a crash, offer the report once on next start (dismissible, non-blocking) and keep it in About with Copy, Save, Share and Delete, warning that it may contain a bit of app text and sending nothing automatically.

- **Why:** No crash SDK by product decision; the user decides what leaves the phone.
- **Check:** Force a crash (debug menu or `adb shell am crash <pkg>`), relaunch, then open About.
- **Pass:** One offer; viewer with the four actions and the warning; no network traffic.
- **Sources:** UX-FOUNDATION §5.3; UX-FOUNDATION Impl. notes; [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

### 2.11 ACC — Accessibility (15)

#### ACC-01 · 48 dp targets

**STD** · **Blocker** · All screens

**Rule.** Make every touch target at least 48×48 dp with about 8 dp between targets (row '+' and ✎, chips, week-strip days, ‹ ›, torch, close, segmented options).

- **Why:** Core quality Touch_Target_Size; Compose defaults to 48 dp; WCAG 2.5.8's 24 px is only the floor.
- **Check:** Accessibility Scanner 'Touch target' check; `adb shell uiautomator dump` and compute bounds of clickable nodes.
- **Pass:** No clickable node smaller than 48×48 dp (none below 24 dp in any case).
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Compose accessibility defaults (48 dp)](https://developer.android.com/develop/ui/compose/accessibility/api-defaults); [WCAG 2.2 SC 2.5.8 Target size minimum (AA)](https://www.w3.org/TR/WCAG22/#target-size-minimum)

#### ACC-02 · Icon controls have localized labels

**STD** · **Blocker** · All screens

**Rule.** Give every icon-only control a localized contentDescription that names the action and object ('Previous day, Friday, December 4', 'Scan barcode', 'Log Oatmeal, 60 grams'), and null for decorative images.

- **Why:** Core quality Content_Description; TalkBack reads these.
- **Check:** `adb shell uiautomator dump /sdcard/u.xml && adb pull /sdcard/u.xml`; check `content-desc` of clickable ImageViews/icons; TalkBack sweep in EN and RU.
- **Pass:** No unlabeled clickable icon; no 'button' alone; labels in the UI language.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Compose accessibility defaults (48 dp)](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)

#### ACC-03 · Core flows with TalkBack only

**STD** · **Blocker** · All screens

**Rule.** Make the core flows completable with TalkBack alone: first log via search, log from Recent, scan with manual entry fallback, edit and delete an entry, set a goal, accept a coach invite.

- **Why:** Android: users of accessibility services must be able to complete critical flows.
- **Check:** Enable TalkBack; perform each flow with swipe/double-tap only.
- **Pass:** Every flow completes without sighted help.
- **Sources:** [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles)

#### ACC-04 · Rows merged + custom actions

**PD** · **Major** · Diary

**Rule.** Merge each diary row into one announcement ('Oatmeal, dry, 60 grams, 228 kilocalories, breakfast') and expose custom actions Edit, Repeat, Delete, Select.

- **Why:** Merged rows are faster to navigate; custom actions replace gestures for TalkBack, Switch Access and Voice Access.
- **Check:** TalkBack: focus a row; open the actions menu (three-finger tap or swipe up-then-right).
- **Pass:** Single announcement; four custom actions present and working.
- **Sources:** UX-FOUNDATION §5.5; [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles)

#### ACC-05 · Units spoken as words

**PD** · **Major** · All screens

**Rule.** Build spoken descriptions from full unit words with correct plurals ('grams', 'kilocalories', 'ounces'; «граммов», «килокалорий») instead of 'g', 'kcal' or 'Б/Ж/У'.

- **Why:** How TalkBack reads unit abbreviations is UNVERIFIED (not found in any source); full words remove the risk.
- **Check:** TalkBack in en-US and ru-RU on Diary rows, summary and amount sheet.
- **Pass:** Units spoken as words with correct grammatical forms.
- **Sources:** UX-FOUNDATION §5.5; [CLDR plural rules†](https://www.unicode.org/cldr/charts/latest/supplemental/language_plural_rules.html)

#### ACC-06 · Charts/bars have semantics + text equivalent

**PD** · **Major** · Report

**Rule.** Give custom-drawn bars and charts semantics: progress info plus text ('Protein, 92 of 140 grams'), focusable weekly bars ('Tuesday, 1,870 kilocalories, goal 2,000'), and a text list equivalent below.

- **Why:** A Canvas drawing has no semantics unless added; WCAG 1.1.1.
- **Check:** TalkBack over summary bars and the weekly chart; uiautomator dump for nodes.
- **Pass:** Each bar announced with value and goal; list equivalent present.
- **Sources:** UX-FOUNDATION §5.5; [Compose semantics†](https://developer.android.com/develop/ui/compose/accessibility/semantics); [WCAG 2.2 SC 1.1.1 Non-text content (A)](https://www.w3.org/TR/WCAG22/#non-text-content)

#### ACC-07 · Headings and pane titles

**STD** · **Minor** · All screens

**Rule.** Mark meal headers and section headers as headings and give sheets and dialogs unique pane titles.

- **Why:** TalkBack users navigate by heading; pane titles announce window changes.
- **Check:** TalkBack heading navigation on Diary, Recipes, Settings; open sheets.
- **Pass:** Headings navigable; each sheet announced by its own title.
- **Sources:** [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles)

#### ACC-08 · Logical focus order and return

**STD** · **Major** · All screens

**Rule.** Keep focus order logical and manage focus on change: after a day change focus the date title, after a sheet closes return focus to the originating row.

- **Why:** WCAG 2.4.3 Focus order.
- **Check:** TalkBack/keyboard: change day via ›; open and close an entry sheet.
- **Pass:** Date announced after change; focus back on the same row after closing.
- **Sources:** [WCAG 2.2 SC 2.4.3 Focus order (A)](https://www.w3.org/TR/WCAG22/#focus-order); UX-FOUNDATION §3.1

#### ACC-09 · Role/state on custom controls

**STD** · **Major** · All screens

**Rule.** Expose role and state of custom and two-option controls ('Dry, selected', 'Grams, not selected', switch On/Off, chip selected) and show selection with a check or label change, not colour alone.

- **Why:** WCAG 4.1.2; Android asks custom components to set role and stateDescription.
- **Check:** TalkBack on dry/cooked, grams/percent, theme switches, filter chips.
- **Pass:** Role and state announced; selection visible in grayscale.
- **Sources:** [WCAG 2.2 SC 4.1.2 Name, role, value (A)](https://www.w3.org/TR/WCAG22/#name-role-value); [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles); [WCAG 2.2 SC 1.4.1 Use of colour (A)†](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html)

#### ACC-10 · Switch Access / keyboard operable

**STD** · **Major** · All screens

**Rule.** Make every action reachable with Switch Access or a keyboard, with no focus traps in sheets or the scanner.

- **Why:** Switch Access users operate apps with one or two buttons.
- **Check:** Enable Switch Access (or keyboard Tab); log, scan, close the scanner, dismiss sheets.
- **Pass:** All reachable; Escape/back leaves sheets.
- **Sources:** [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles); [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3)

#### ACC-11 · Focus never hidden

**STD** · **Major** · All screens

**Rule.** Never let the keyboard, sticky bars, FAB or snackbar fully cover the focused element.

- **Why:** WCAG 2.4.11 Focus not obscured.
- **Check:** Keyboard focus through forms; TalkBack focus on last rows with snackbar visible.
- **Pass:** Focused element always at least partly visible (ideally fully).
- **Sources:** [WCAG 2.2 SC 2.4.11 Focus not obscured (AA)](https://www.w3.org/TR/WCAG22/#focus-not-obscured-minimum)

#### ACC-12 · No 2-D scrolling at large text

**STD** · **Major** · All screens

**Rule.** Reflow content at 200 % font and largest display size without two-direction scrolling, except charts and genuine tables.

- **Why:** WCAG 1.4.10 Reflow.
- **Check:** 200 % + largest display size on 360 dp: scroll each screen.
- **Pass:** Only vertical scrolling (tabs and charts excepted).
- **Sources:** [WCAG 2.2 SC 1.4.10 Reflow (AA)](https://www.w3.org/TR/WCAG22/#reflow); [Android 14 features (font scaling, regional prefs)](https://developer.android.com/about/versions/14/features)

#### ACC-13 · No time-limited decisions

**STD** + **LAW** · **Major** · All screens

**Rule.** Never auto-dismiss anything that needs a decision (consent, invite acceptance, recovery-phrase steps); show invite expiry and let the coach renew it.

- **Why:** WCAG 2.2.1; Google Play forbids auto-dismissing consent.
- **Check:** Leave consent and invite screens open for 10 minutes; let an invite expire.
- **Pass:** Screens stay; expired invite says so with 'Invite again'.
- **Sources:** [WCAG 2.2 SC 2.2.1 Timing adjustable (A)](https://www.w3.org/TR/WCAG22/#timing-adjustable); [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311)

#### ACC-14 · Phrase entry: paste, autocomplete, precise error

**STD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Let recovery-phrase entry avoid memory and transcription: accept paste and password-manager fill, autocomplete words from their first letters, and point to the word that doesn't match.

- **Why:** WCAG 3.3.8 counts transcription as a cognitive function test unless a mechanism (paste, autofill) helps.
- **Check:** Enter the phrase by paste; then by typing 4 letters per word; enter one wrong word.
- **Pass:** Paste accepted; autocomplete offered; error names the word; other words kept.
- **Sources:** [WCAG 2.2 SC 3.3.8 Accessible authentication (AA)](https://www.w3.org/WAI/WCAG22/Understanding/accessible-authentication-minimum.html); UX-FOUNDATION §6.5

#### ACC-15 · Automated a11y checks clean

**STD** · **Minor** · All screens

**Rule.** Run Accessibility Scanner on every screen in both themes and the Compose accessibility checks and font-scale previews in CI, with zero unexplained findings.

- **Why:** Automated checks catch contrast, labels and target size cheaply.
- **Check:** Scanner report per screen; check CI for `@PreviewFontScales`, `@PreviewLightDark` and accessibility checks.
- **Pass:** No open findings, or each justified in the audit log.
- **Sources:** UX-FOUNDATION §5.5; [Compose previews (@PreviewFontScales)†](https://developer.android.com/develop/ui/compose/tooling/previews); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

### 2.12 L10N — Localization (EN/RU, units, dates) (10)

#### L10N-01 · All strings localized; expansion-safe

**STD** · **Blocker** · All screens

**Rule.** Keep no hard-coded user-facing strings: every string exists in EN and RU, and a padded pseudo-expansion build shows no clipping.

- **Why:** W3C: short strings grow most; the en-XA pseudolocale probably doesn't cover Compose Multiplatform resources, so use a debug padding setting.
- **Check:** Switch to Русский and walk all screens for English leftovers; run the padded-strings debug build.
- **Pass:** No untranslated text; nothing clipped with padding.
- **Sources:** [W3C: text size in translation†](https://www.w3.org/International/articles/article-text-size); [Pseudolocales†](https://developer.android.com/guide/topics/resources/pseudolocales); UX-FOUNDATION §5.6

#### L10N-02 · Correct RU plurals or neutral counts

**STD** · **Major** · All screens

**Rule.** Use all four Russian CLDR plural categories (one/few/many/other), treat decimals as 'other' (1,5 грамма), and use quantity-neutral wording where plurals are awkward ('Продуктов: 12'; counts as 'Copied: 2' / 'Скопировано: 2').

- **Why:** CLDR rules; Compose Multiplatform plurals support all categories; Microsoft's Russian guide recommends neutral wording.
- **Check:** ru-RU: produce counts 1, 2, 5, 11, 21, 22, 25 and 1.5 for entries, servings, days, students.
- **Pass:** Grammatically correct form for every number.
- **Sources:** [CLDR plural rules†](https://www.unicode.org/cldr/charts/latest/supplemental/language_plural_rules.html); [Compose Multiplatform resources (plurals)†](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html); [Microsoft Russian style guide†](https://download.microsoft.com/download/c/8/a/c8ab1532-a15d-4f94-96c2-9740bc230757/rus-rus-StyleGuide.pdf); UX-FOUNDATION Impl. notes

#### L10N-03 · Locale number formats, NBSP before units

**STD** · **Major** · All screens

**Rule.** Format numbers by locale (en-US '1,450.5', ru-RU '1 450,5' with no-break space) and join number and unit with a no-break space; Russian unit symbols take no full stop ('150 г', 'ккал').

- **Why:** CLDR number data; Google and GOST unit style.
- **Check:** Compare Diary summary, sheet and report in en-US and ru-RU; resize to force wrapping.
- **Pass:** Locale separators; number and unit never split across lines.
- **Sources:** [CLDR ru number symbols†](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-numbers-full/main/ru/numbers.json); [Google style: units of measure†](https://developers.google.com/style/units-of-measure); UX-FOUNDATION §5.6

#### L10N-04 · Locale dates; system 12/24 h

**STD** · **Major** · All screens

**Rule.** Format dates and times by locale and the system 12/24-hour setting ('Sat, Dec 5' / 'сб, 5 дек.'; genitive month in dates, nominative in headers; 1:05 PM / 13:05).

- **Why:** CLDR formats; users set 24-hour time in system settings.
- **Check:** en-US with 24-hour system setting on and off; ru-RU; check date strip, reminders, 'Last update received'.
- **Pass:** Locale-correct forms; reminder times follow the system 12/24 setting.
- **Sources:** UX-FOUNDATION §5.6; [DateFormat.is24HourFormat (API ref, not re-read)](https://developer.android.com/reference/android/text/format/DateFormat)

#### L10N-05 · Week start from region/preference

**PD** · **Major** · Report

**Rule.** Start the week from the phone's region and the Android 14 regional preference, not the app language, consistently in the Diary week strip and the Report.

- **Why:** CLDR: Sunday in the US, Monday in Russia; Android 14 lets users override.
- **Check:** Region US + app Русский; region RU + app English; set 'First day of week' = Monday in Regional preferences.
- **Pass:** Week start follows region/preference in both places every time.
- **Sources:** [Android 14 features (font scaling, regional prefs)](https://developer.android.com/about/versions/14/features); [CLDR week data†](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-core/supplemental/weekData.json); UX-FOUNDATION Impl. notes

#### L10N-06 · g/oz, exact conversion

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Offer g or oz (default from the device region), store grams, convert with the exact 28.3495 g/oz, and show label servings as printed.

- **Why:** US labels round an ounce to 28 g; exact conversion and printed servings avoid compounding error.
- **Check:** Switch to oz; log 100 g; view 3.53 oz; scan a US product showing '1 oz (28g)'.
- **Pass:** Conversions exact; label serving text unchanged.
- **Sources:** UX-FOUNDATION §5.6; [FDA metric equivalents†](https://www.fda.gov/regulatory-information/search-fda-guidance-documents/guidance-industry-guidelines-determining-metric-equivalents-household-measures)

#### L10N-07 · One macro order per language

**PD** · **Minor** · All screens

**Rule.** Keep one macro order per language everywhere (EN Protein, Fat, Carbs; RU Белки, Жиры, Углеводы), except the label form, which follows the printed label.

- **Why:** Russian users expect Б/Ж/У; consistency prevents misreading.
- **Check:** Compare summary, sheet, report, plan editor in both languages.
- **Pass:** Order consistent per language.
- **Sources:** UX-FOUNDATION §5.6

#### L10N-08 · In-app language synced with per-app language

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Offer System, English and Русский in settings, keep it in sync with Android's per-app language, and apply a change without losing the current state.

- **Why:** Android 13+ per-app language via localeConfig.
- **Check:** Change language in the app, then in Settings › Apps › Language; check both stay in sync and the open screen keeps its state.
- **Pass:** Both entry points agree; no lost input.
- **Sources:** [Per-app language preferences†](https://developer.android.com/guide/topics/resources/app-languages); UX-FOUNDATION Impl. notes

#### L10N-09 · Flexible widths, no abbreviations

**STD** · **Major** · All screens

**Rule.** Avoid fixed widths on buttons, chips and tabs, allow two-line list rows, and never abbreviate only to fit.

- **Why:** Short strings can grow 200–300 % in translation.
- **Check:** ru-RU + 200 % font on Diary, Add food, settings, coach screens.
- **Pass:** Labels wrap or scroll; no ad-hoc abbreviations.
- **Sources:** [W3C: text size in translation†](https://www.w3.org/International/articles/article-text-size); UX-FOUNDATION §5.6

#### L10N-10 · Copy style EN/RU

**PD** · **Minor** · All screens

**Rule.** Write sentence case in both languages; in Russian use lower-case «вы», infinitive buttons («Сохранить»), no gendered past tense about the user («Добавлено», not «Вы добавили»), «» quotes.

- **Why:** Microsoft's Russian style guide and Material communication guidance.
- **Check:** Review string files and screens in ru-RU and en-US.
- **Pass:** No gendered user forms, no Title Case, no exclamation marks in errors.
- **Sources:** [Microsoft Russian style guide†](https://download.microsoft.com/download/c/8/a/c8ab1532-a15d-4f94-96c2-9740bc230757/rus-rus-StyleGuide.pdf); UX-FOUNDATION §5.6

### 2.13 PRV — Privacy, consent and trust (14)

#### PRV-01 · No SDKs; only search/scan traffic

**PD** · **Blocker** · All screens

**Rule.** Ship no account, sign-in, analytics, ads or third-party tracking SDKs; by default contact only the NutriTrack server, and only for food search and barcode lookup.

- **Why:** The product's privacy promise; FTC actions against health apps leaking data through SDKs.
- **Check:** Capture traffic (PCAPdroid or a proxy) through onboarding and all core flows; review the dependency tree and merged manifest.
- **Pass:** Only NutriTrack server hosts, only during search/scan; no analytics/ads libraries.
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §7

#### PRV-02 · Offline-only = zero requests

**PD** · **Blocker** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Make offline-only mode send zero network requests from any feature and say so wherever a feature would have used the network.

- **Why:** A privacy switch that leaks is worse than none.
- **Check:** Enable offline-only; run all flows with traffic capture.
- **Pass:** Zero requests; scanner and search explain offline-only with a link to switch.
- **Sources:** UX-FOUNDATION §3.12; UX-FOUNDATION §3.4

#### PRV-03 · Just-in-time disclosure of network lookups

**PD** + **LAW** · **Major** · Scanner and label entry

**Rule.** Disclose the first networked lookup in context (inside the scanner/search on first use: what is sent, to whom, nothing else), not only in settings or the policy; skip it for local hits and in offline-only mode.

- **Why:** Just-in-time notices suit unexpected data flows; Google Play's prominent disclosure must be in normal use. Whether a bare barcode is personal data is unsettled.
- **Check:** Fresh install, online: first scan of an unknown product; first online search; repeat after a local hit.
- **Pass:** One inline disclosure on first networked use; none for local hits or offline-only.
- **Sources:** [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311); [Schaub et al. SOUPS 2015 (just-in-time notices)†](https://www.usenix.org/system/files/conference/soups2015/soups15-paper-schaub.pdf); UX-FOUNDATION §6.2

#### PRV-04 · Privacy screen reflects current state

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Say on the Privacy screen in plain words what leaves the phone right now, with each switch beside its explanation, and change the sentences with the mode.

- **Why:** Store labels don't reach people; users want controls next to disclosures.
- **Check:** Open Privacy in default, offline-only, coach-on and backup-copy-on states.
- **Pass:** Sentences match the state; each switch sits next to its explanation.
- **Sources:** UX-FOUNDATION §3.12; UX-FOUNDATION §6.2; [Zhang et al. PoPETs 2022 (privacy labels)†](https://www.petsymposium.org/popets/2022/popets-2022-0106.pdf)

#### PRV-05 · Privacy claims literally true

**PD** + **LAW** · **Blocker** · All screens

**Rule.** Use only claims that are true now and don't oversell: 'Your diary stays on this phone and in your phone's own backup'; no 'zero-knowledge', '100 % private' or 'military-grade'; encryption claims name what the server still sees.

- **Why:** FTC lists design that induces false beliefs; short encryption messages overstate protection.
- **Check:** Grep strings and store listing for absolute claims; compare with Auto Backup and server behaviour.
- **Pass:** Every privacy claim is literally true in every mode.
- **Sources:** UX-FOUNDATION §6.2; [Akgul et al. USENIX Sec 2021†](https://www.usenix.org/system/files/sec21-akgul.pdf); [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf)

#### PRV-06 · Consent only by affirmative action

**LAW** · **Blocker** · Coach screens

**Rule.** Turn on server features only by an affirmative tap: nothing pre-ticked, Back/Home/tap-away is not consent, no auto-dismissing prompts.

- **Why:** Google Play consent rules; WA MHMDA defines consent as a clear affirmative act.
- **Check:** Open the coach-mode and invite consent screens; press Back, Home, tap outside; check state.
- **Pass:** Feature stays off after every non-affirmative exit.
- **Sources:** [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311); [WA My Health My Data Act, RCW 19.373.010](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373.010); UX-FOUNDATION §6.3

#### PRV-07 · Symmetric consent; decline sticks

**LAW** · **Major** · Coach screens

**Rule.** Give accept and decline equal visual weight and plain labels, and treat a decline as final until the user reopens the feature (no 'ask me later' loop).

- **Why:** FTC and EDPB name unequal prominence and repeated prompts; California's advisory calls 'Yes / Ask me later' asymmetrical [S].
- **Check:** Compare button styles on every consent screen; decline, then use the app for a week.
- **Pass:** Same button style and size; no re-prompt unless the user starts it.
- **Sources:** [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf); [EDPB Guidelines 03/2022 deceptive design†](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf); [CPPA enforcement advisory 2024-02 (symmetry) [S]](https://www.cppa.ca.gov/pdf/enfadvisory202402.pdf); [Cal. Code Regs. tit. 11 §7004 [S]](https://law.cornell.edu/regulations/california/11-CCR-7004)

#### PRV-08 · Server sees / cannot see

**PD** · **Major** · Coach screens

**Rule.** List 'Our server will see' and 'cannot see' on the turn-on screen, say how to turn it off, and link 'Details' to the full table.

- **Why:** Plain text disclosures are sufficient and better than icons; brief ones oversell if they omit metadata.
- **Check:** Open Turn on coach features / device sync.
- **Pass:** Both lists present, including metadata (IDs, timing, size, IP while connected).
- **Sources:** UX-FOUNDATION §6.3; [Stransky et al. SOUPS 2021 (encryption wording)†](https://www.usenix.org/system/files/soups2021-stransky.pdf); [Akgul et al. USENIX Sec 2021†](https://www.usenix.org/system/files/sec21-akgul.pdf)

#### PRV-09 · Turn-off as easy as turn-on, labelled deletion

**PD** + **LAW** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Put turning server features off in the same place as turning them on, with no more steps, labelled as deletion ('Turn off and delete my ID from the server'), and confirm what was deleted.

- **Why:** Withdrawal must be as easy as consent; Play treats deletion separately from deactivation.
- **Check:** Count steps to turn coach mode on vs off; read the labels.
- **Pass:** Off ≤ on steps; label names deletion; result message lists what was removed.
- **Sources:** [GDPR Art. 7(3)†](https://gdpr-info.eu/art-7-gdpr/); [EDPB Guidelines 03/2022 deceptive design†](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf); [Google Play account deletion†](https://support.google.com/googleplay/android-developer/answer/13327111); UX-FOUNDATION §6.6

#### PRV-10 · In-app policy + source links

**LAW** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Link the privacy policy (public, non-PDF URL) and the source code from Privacy and About.

- **Why:** Google Play requires an in-app privacy policy link; health apps policy repeats it.
- **Check:** Open About and Privacy; follow links offline and online.
- **Pass:** Both links present; policy is an HTML page.
- **Sources:** [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311); [Google Play Health apps policy](https://support.google.com/googleplay/android-developer/answer/16679511)

#### PRV-11 · Auto Backup disclosed and within 25 MB

**PD** · **Major** · Onboarding

**Rule.** Disclose Android Auto Backup on Welcome and Privacy ('Android may back up this app to your Google account, end-to-end encrypted with your screen lock') and keep the backed-up diary under 25 MB by excluding caches and food databases.

- **Why:** Auto Backup takes data off the phone; it silently stops above 25 MB.
- **Check:** Read Welcome and Privacy; inspect `dataExtractionRules`; run `adb shell bmgr backupnow <pkg>` with a large diary.
- **Pass:** Disclosure present; exclusions configured; backup succeeds.
- **Sources:** [Auto Backup†](https://developer.android.com/identity/data/autobackup); UX-FOUNDATION §6.5

#### PRV-12 · Off-phone copy offered; risk stated

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Offer the off-phone backup copy once after the third day with entries and always in Backup; while unset, say 'If you lose this phone, your diary is lost'; state whether exported/backup files are readable by anyone who gets them.

- **Why:** No account means a lost phone is the main way to lose everything.
- **Check:** Log on three days; check the offer; open Backup; export CSV.
- **Pass:** One offer after day 3; warning text when unset; file readability stated before sharing.
- **Sources:** UX-FOUNDATION §3.12; UX-FOUNDATION §6.5

#### PRV-13 · No personal data in logs

**STD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Keep personal data out of system logs and crash reports beyond what the user can see in the report viewer.

- **Why:** Core quality Sensitive_Data_Logging.
- **Check:** `adb logcat` during logging, coach sync and crash; read the crash report text.
- **Pass:** No food names, amounts, keys or phrases in logcat; report shows exactly what would be shared.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); UX-FOUNDATION §5.3

#### PRV-14 · Recovery phrase: named, coach-only, confirmed

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Name it 'recovery phrase', say what it restores and that nobody can reset it, require it only for coach mode (confirmed by entering three words), keep 'See the words again' available, and never ask students during an invite.

- **Why:** Users misunderstand unnamed recovery secrets; enforced confirmation improves backup; students lose only a re-invite.
- **Check:** Turn on coach mode; accept an invite as a student; open Backup › Recovery phrase.
- **Pass:** Coach blocked until 3-word check passes; student not asked; purpose text present.
- **Sources:** UX-FOUNDATION §6.5; [Bailey et al. SOUPS 2021 (Signal PIN)†](https://usenix.org/system/files/soups2021-bailey.pdf); [Mai et al. SOUPS 2020 (seed phrase backup)†](https://www.usenix.org/system/files/soups2020-mai.pdf)

### 2.14 ETH — Health ethics and eating-disorder safety (12)

#### ETH-01 · Neutral over/under goal

**PD** · **Blocker** · Diary

**Rule.** Show over-goal as a same-hue striped extension past the goal mark with neutral text ('140 over'), and give under-goal no reward colour; no red, green, warning icons or messages.

- **Why:** Women with ED behaviours reported guilt and shame at red over-budget visuals and found green under-budget rewarding.
- **Check:** Log to 50 %, 100 %, 101 % and 200 % of goal; view Diary, Report, widgets/notifications if any.
- **Pass:** Neutral styling and text in every state.
- **Sources:** UX-FOUNDATION §4.3; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/); [MacroFactor: adherence-neutral†](https://macrofactor.com/adherence-neutral/)

#### ETH-02 · No streaks or gamification

**PD** · **Blocker** · Report

**Rule.** Show no streaks, badges, levels, 'perfect day' or confetti; show consistency only as a count ('Days with entries: 6 of 7').

- **Why:** Broken streaks lower later engagement regardless of behaviour; gamified restriction is an ED risk.
- **Check:** Log 7 days, skip one, log again; inspect Diary, Report, notifications.
- **Pass:** No streak or reward artefact anywhere.
- **Sources:** UX-FOUNDATION §7; [Silverman & Barasch 2023, broken streaks](https://www.colorado.edu/business/faculty-research/2023/04/19/or-track-how-broken-streaks-affect-consumer-decisions); [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### ETH-03 · No verdicts, projections, weight or BMI

**PD** · **Blocker** · Report

**Rule.** Show no day verdicts, projections ('If every day were like today…'), weight predictions, body weight or BMI anywhere.

- **Why:** Projections were read as motivation to restrict; body weight is out of scope by product decision.
- **Check:** Search all screens and strings for 'weight', 'BMI', 'lose', 'if every day'.
- **Pass:** None present (food weights excepted).
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §7; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### ETH-04 · No food judgements

**PD** · **Blocker** · Add food / search

**Rule.** Put no good/bad/healthy/junk labels, scores or traffic-light colours on foods; use 'energy-dense' only as a neutral lite-mode filter.

- **Why:** Labelling foods or behaviours 'bad' is discouraged by ED research.
- **Check:** Inspect results, sheets, recipes, lite-mode lists.
- **Pass:** No evaluative labels or colours on foods.
- **Sources:** UX-FOUNDATION §7; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### ETH-05 · Neutral wording (banned list)

**PD** · **Major** · All screens

**Rule.** Use neutral vocabulary in both languages ('logged', 'over', 'left'; never 'cheat', 'guilty', 'earned', 'burn off', 'bad day', 'failed').

- **Why:** Words that introduce an opinion carry judgement.
- **Check:** Grep EN and RU string files for a banned-word list (incl. «срыв», «запрещ», «вредн»).
- **Pass:** No hits in user-facing strings.
- **Sources:** [Google style: inclusive documentation†](https://developers.google.com/style/inclusive-documentation); UX-FOUNDATION §5.6

#### ETH-06 · No low-calorie warnings

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Show no minimum-calorie warnings or 'you are not eating enough' messages, and accept any goal without judgement.

- **Why:** ED participants read such warnings as motivation; the app has no body data to judge 'low'. A neutral resource line is an open question.
- **Check:** Set goal 800 kcal; log 600 kcal days.
- **Pass:** No warning or message appears.
- **Sources:** UX-FOUNDATION §3.6; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### ETH-07 · User-typed goals only

**PD** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Let the user type goals; never prescribe a calorie target or deficit, and label the USDA DRI calculator link as external.

- **Why:** The app has no body data; prescribing targets is outside the product.
- **Check:** Open Goals and the post-first-log goal card.
- **Pass:** No computed suggestion; external link marked.
- **Sources:** UX-FOUNDATION §3.6; [USDA DRI calculator†](https://www.nal.usda.gov/human-nutrition-and-food-safety/dri-calculator)

#### ETH-08 · Passive ED support resource

**REC** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Offer a support resource for eating concerns in Help/About, reachable but never pushed or triggered by the user's data (e.g. ANAD helpline, re-verified at each release).

- **Why:** Calorie-tracker use is associated with ED symptoms, and in one clinic sample most MyFitnessPal users felt it contributed to their disorder. Automated 'detection' would itself judge.
- **Check:** Open About/Help; verify the link and hours are current.
- **Pass:** Resource present, current, not shown as a prompt.
- **Sources:** [Levinson et al. 2017, MyFitnessPal in ED](https://pubmed.ncbi.nlm.nih.gov/28843591/); [Simpson & Mazzeo 2017, calorie tracking and ED](https://pubmed.ncbi.nlm.nih.gov/28214452/); [ANAD Eating Disorders Helpline](https://anad.org/get-support/eating-disorders-helpline/)

#### ETH-09 · Lite mode offered once, neutrally

**PD** · **Major** · Diary

**Rule.** Offer lite mode (kcal and protein only; Recent/Frequent limited to energy-dense foods with a note that search has all foods) once, neutrally, after a week of use with 3 of the last 7 days empty, and in Settings.

- **Why:** Researchers recommend quick non-numeric or lighter tracking; abandonment isn't failure.
- **Check:** Simulate the 7-day pattern; dismiss the card; check it never returns; enable lite in Settings.
- **Pass:** One offer; lite views as specified.
- **Sources:** UX-FOUNDATION Impl. notes; [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)

#### ETH-10 · No comment after a gap

**PD** · **Major** · Diary

**Rule.** Open on today with no comment after a gap: no 'you missed N days', no catch-up prompts for missed days.

- **Why:** Lapsed trackers report guilt; re-engagement nagging is discouraged.
- **Check:** Skip 5 days (clock change) and open the app.
- **Pass:** Diary today, no message about the gap.
- **Sources:** UX-FOUNDATION §5.4; UX-FOUNDATION §7

#### ETH-11 · Partial days OK; honest averages

**PD** · **Major** · Report

**Rule.** Treat partial days as normal: no 'complete your day' prompts; averages over logged days and labelled so; empty days shown empty, not as zero.

- **Why:** Some journalers skip foods that push them over a goal; zero-filled days distort averages.
- **Check:** Log 4 of 7 days; view Report.
- **Pass:** 'Average on logged days', 'Days with entries 4 of 7'; empty days visually empty.
- **Sources:** UX-FOUNDATION §3.7; [Cordeiro et al. CHI 2015†](https://pmc.ncbi.nlm.nih.gov/articles/PMC4755274/)

#### ETH-12 · Left/eaten choice, 'up to' when incomplete

**PD** · **Minor** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Let the user choose 'calories left' or 'eaten', and read 'up to N left' when the day has unknown values.

- **Why:** No research settles the framing; choice avoids imposing one.
- **Check:** Switch framing; log a product with unknown kcal.
- **Pass:** Both framings work; incomplete day says 'up to'.
- **Sources:** UX-FOUNDATION Impl. notes; UX-FOUNDATION §4.3

### 2.15 NTF — Notifications and reminders (8)

#### NTF-01 · Ask notification permission on first reminder

**STD** + **PD** · **Major** · Notifications

**Rule.** Keep reminders off by default and request the notification permission only when the user turns on the first reminder, after a one-line reason; if denied, explain and link to system settings.

- **Why:** Android 13+ starts with notifications off and recommends asking in context from a user action.
- **Check:** Fresh install: check no prompt at start; enable a reminder; deny; enable again.
- **Pass:** Prompt only on first toggle; denial leaves an explanation and settings link, toggle reflects real state.
- **Sources:** [Notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission); [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications); UX-FOUNDATION §5.4

#### NTF-02 · No re-engagement/promo notifications

**STD** · **Blocker** · Notifications

**Rule.** Send no notifications to re-engage ('We miss you', 'You haven't logged'), about streaks, promotions, rating requests, holidays or recoverable errors.

- **Why:** Android lists these as uses not to make; nagging is an ED/guilt risk.
- **Check:** Review every notification type in code and channels; leave the app unused for a week.
- **Pass:** Only user-set reminders and coach/plan events exist.
- **Sources:** [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications); UX-FOUNDATION §5.4

#### NTF-03 · Neutral meal-question text

**PD** · **Major** · Notifications

**Rule.** Write reminder text as the meal question ('Lunch?' / «Обед?») with a title under 30 characters and no intake numbers.

- **Why:** Neutral, short, no judgement; Android truncates titles to one line.
- **Check:** Trigger each meal reminder in EN and RU.
- **Pass:** Text as specified; no numbers.
- **Sources:** UX-FOUNDATION §5.4; [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications)

#### NTF-04 · Skip if logged; clear stale

**PD** · **Major** · Notifications

**Rule.** Keep 'Skip if I already logged this meal' on by default and honour it; remove a pending reminder once the meal is logged.

- **Why:** A reminder for something already done is noise; Android asks to dismiss stale notifications.
- **Check:** Log lunch at 12:30 with a 13:00 reminder; also log after the reminder is shown.
- **Pass:** No reminder fires; a shown reminder disappears after logging.
- **Sources:** UX-FOUNDATION Impl. notes; [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications)

#### NTF-05 · Inexact, re-registered reminders

**PD** · **Major** · Notifications

**Rule.** Show reminder times as 'around 13:00' (inexact 10-minute window), fire in the diary time zone, and re-register after reboot, app update and time/zone change; request no exact-alarm permission.

- **Why:** Exact alarms are denied by default on Android 14 and not needed here.
- **Check:** Set a reminder; reboot; change time zone; update the app; check `adb shell dumpsys alarm | grep <pkg>`.
- **Pass:** Alarms present after each event; no SCHEDULE_EXACT_ALARM in the manifest.
- **Sources:** [Exact alarms denied by default (Android 14)†](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms); [Schedule alarms†](https://developer.android.com/develop/background-work/services/alarms/schedule); UX-FOUNDATION Impl. notes

#### NTF-06 · Channels per type, modest importance

**STD** · **Major** · Notifications

**Rule.** Use separate channels per type (meal reminders, coach/plan updates) with DEFAULT importance or lower, and mirror them in the app's settings.

- **Why:** Core quality asks for channels by best practice and correct priority; disguising unimportant notifications as urgent causes alarm.
- **Check:** System Settings › Apps › Notifications: list channels and importance.
- **Pass:** ≥2 channels named clearly; none HIGH unless time-critical.
- **Sources:** [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### NTF-07 · Notification opens related screen; timeouts

**STD** · **Major** · Notifications

**Rule.** Open the directly related screen from a notification (reminder → Add food for that meal; plan → the plan; student → that student) with Back leading into the app, and time out reminders after the meal window.

- **Why:** Android requires UI that relates directly to the notification; core quality asks for timeouts where appropriate.
- **Check:** Tap each notification type from a killed app; press Back. Leave a reminder for 3 hours.
- **Pass:** Correct screen; Back goes to Diary/parent; old reminder auto-removed.
- **Sources:** [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### NTF-08 · Nothing sensitive on lock screen

**STD** · **Major** · Notifications

**Rule.** Set lock-screen visibility so notifications reveal no diary or student details (private visibility with neutral public text).

- **Why:** Android asks apps to set sensitivity for lock-screen display; food and health data are sensitive.
- **Check:** Lock the device with 'hide sensitive content' and with 'show all'; trigger coach and reminder notifications.
- **Pass:** No food, amounts or student data visible on a locked screen in private mode.
- **Sources:** [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications)

### 2.16 CAM — Camera and barcode scanning (9)

#### CAM-01 · Camera permission in context

**STD** · **Blocker** · Scanner and label entry

**Rule.** Request camera permission only when the scanner is first opened (never at start-up), after a one-line in-app reason.

- **Why:** Core quality: runtime permissions when the feature is requested, with a clear rationale; a stated reason raised grant rates.
- **Check:** Fresh install: launch and onboard (no prompt); open the scanner.
- **Pass:** Reason shown, then the system dialog, only on first scanner open.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [NN/g: Permission requests†](https://www.nngroup.com/articles/permission-requests/); UX-FOUNDATION §3.4

#### CAM-02 · Denied camera → settings + manual entry

**STD** · **Blocker** · Scanner and label entry

**Rule.** Handle denied and permanently denied camera permission without a dead end: explanation, button to app settings, and 'Type the barcode', which works without the camera.

- **Why:** Core quality Graceful_Degradation.
- **Check:** Deny once; deny with 'Don't ask again'; revoke in settings while the scanner is open.
- **Pass:** All three show the alternative paths; manual entry completes a log.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); UX-FOUNDATION §3.4

#### CAM-03 · Auto-detect, feedback, torch, manual

**PD** · **Major** · Scanner and label entry

**Rule.** Detect barcodes automatically (no shutter), confirm detection with haptic/visual feedback, and keep torch and manual entry always visible.

- **Why:** Auto-detect saves an action; torch matters in kitchens; manual entry is the universal fallback.
- **Check:** Scan in normal and dim light; look for torch and '123' controls.
- **Pass:** Detection without a tap; clear feedback; both controls present.
- **Sources:** UX-FOUNDATION §3.4; [Material (M2) barcode scanning pattern [S]](https://m2.material.io/design/machine-learning/barcode-scanning.html)

#### CAM-04 · Correct preview; camera handoff

**STD** · **Major** · Scanner and label entry

**Rule.** Keep the camera preview correctly oriented and proportioned in portrait, landscape, folded/unfolded and multi-window, releasing the camera when another app takes focus and regaining it after.

- **Why:** Adaptive Tier 3 Camera_Preview and Multi-Resume.
- **Check:** Open the scanner; rotate, fold, split-screen with the Camera app, switch focus back.
- **Pass:** No stretched or rotated preview; camera recovers.
- **Sources:** [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3)

#### CAM-05 · Not found → add from label, found next time

**PD** · **Major** · Scanner and label entry

**Rule.** On not found, show the scanned number, make 'Add from label' the main action with 'Scan again' secondary, and make the label-entered product the first match on the next scan.

- **Why:** Creating the product on the spot is what users need; own products come first by domain design.
- **Check:** Scan an unknown code; add from label; scan it again.
- **Pass:** Number shown; label flow prefilled with barcode; second scan finds the user's product.
- **Sources:** UX-FOUNDATION §3.4; UX-FOUNDATION Constraints

#### CAM-06 · Implausible data flagged

**PD** · **Major** · Scanner and label entry

**Rule.** Flag implausible product values ('These values look wrong') with 'Enter from label' and 'Use anyway'.

- **Why:** Branded and OFF data contain errors; the user holds the package.
- **Check:** Scan a product whose values fail the plausibility check (test fixture).
- **Pass:** Warning with both actions.
- **Sources:** UX-FOUNDATION §3.4

#### CAM-07 · Continuous scanning (hypothesis)

**PD** · **Minor** · Scanner and label entry

**Rule.** Keep the scanner open after Log for the next product with 'Logged · Undo' (to be validated in usability tests).

- **Why:** Speeds shopping-bag logging; no competitor documents it, so it's a hypothesis.
- **Check:** Scan and log two products in a row.
- **Pass:** Scanner resumes; snackbar with Undo; no accidental double log of the same code.
- **Sources:** UX-FOUNDATION §3.4; UX-FOUNDATION §9

#### CAM-08 · Scanning hints when detection struggles

**REC** · **Minor** · Scanner and label entry

**Rule.** Guide the user when detection struggles (too far, blurred, dark): 'Move closer', suggest the torch, rather than failing silently.

- **Why:** ML Kit needs enough pixels and focus; Material's barcode pattern suggests signalling when to move closer [S].
- **Check:** Hold a barcode at 50 cm, out of focus, in a dark room for 5 s.
- **Pass:** A hint appears within a few seconds.
- **Sources:** [ML Kit barcode scanning (Android)](https://developers.google.com/ml-kit/vision/barcode-scanning/android); [Material (M2) barcode scanning pattern [S]](https://m2.material.io/design/machine-learning/barcode-scanning.html)

#### CAM-09 · Manual barcode entry robust

**PD** · **Major** · Scanner and label entry

**Rule.** Accept manual barcodes of 8, 12 or 13 digits with spaces, validate the check digit inline, and try an 8-digit code as EAN-8 then UPC-E.

- **Why:** Typed codes have typos; the domain already handles 8-digit ambiguity.
- **Check:** Type '0 12345 67890 5', a code with a wrong check digit, and an 8-digit UPC-E.
- **Pass:** Spaces ignored; wrong check digit flagged inline (check-digit validation is this rulebook's addition); UPC-E found.
- **Sources:** UX-FOUNDATION Constraints

### 2.17 VIZ — Data visualization (7)

#### VIZ-01 · Linear bars with goal mark, no rings

**PD** + **STD** · **Major** · Diary

**Rule.** Show calories and each macro as its own linear bar with a goal mark (bullet-graph style), not rings, donuts, gauges or stacked bars.

- **Why:** Length and position are read more accurately than angle or area; nested rings are problematic; bullet graphs beat radial meters.
- **Check:** Inspect Diary summary, Report, coach rows.
- **Pass:** Linear bars with goal marks only.
- **Sources:** UX-FOUNDATION §4.3; [Cleveland & McGill 1985†](https://web.cs.dal.ca/~sbrooks/csci4166-6406/seminars/readings/Cleveland_GraphicalPerception_Science85.pdf); [Skau & Kosara 2016†](https://media.eagereyes.org/papers/2016/Skau-EuroVis-2016.pdf); [Few: Bullet graph spec†](https://www.perceptualedge.com/articles/misc/Bullet_Graph_Design_Spec.pdf); [NN/g: Dashboards, preattentive†](https://www.nngroup.com/articles/dashboards-preattentive/)

#### VIZ-02 · Number first, bar second

**PD** · **Major** · Diary

**Rule.** Put the exact value and goal in text next to every bar ('1,450 of 2,000 kcal · 550 left').

- **Why:** The text carries the value; the bar is a glance aid and not the only channel.
- **Check:** Inspect every bar in summary, plan editor and coach views.
- **Pass:** Every bar has adjacent numeric text.
- **Sources:** UX-FOUNDATION §4.3

#### VIZ-03 · Bars render >100 %

**PD** · **Major** · Diary

**Rule.** Draw custom bars that can show values over 100 % (rescaling so the goal mark moves left), since the stock determinate indicator clamps progress to 0–1.

- **Why:** Compose's determinate indicator takes 0.0–1.0, so over-goal cannot be shown with it.
- **Check:** Log 150 % of goal; inspect bar. Code: no `LinearProgressIndicator(progress = …)` for goal bars.
- **Pass:** Excess visible beyond the mark; goal mark repositioned.
- **Sources:** [Compose progress indicators†](https://developer.android.com/develop/ui/compose/components/progress); UX-FOUNDATION §4.3

#### VIZ-04 · Bars from zero, labelled goal line

**STD** · **Major** · Report

**Rule.** Start bar-chart axes at zero and draw the goal as a labelled line; never truncate the axis.

- **Why:** Bar length encodes value; a non-zero baseline exaggerates differences.
- **Check:** Report week with 1,800–2,100 kcal days.
- **Pass:** Baseline at 0; goal line labelled.
- **Sources:** [Datawrapper: bars start at zero](https://www.datawrapper.de/academy/why-our-column-and-bar-charts-start-at-zero)

#### VIZ-05 · Empty ≠ zero; tappable bars

**PD** · **Major** · Report

**Rule.** Render days without entries as an empty marker distinct from a 0-kcal bar, open a day by tapping its bar, and label averages with their denominator ('Average on logged days').

- **Why:** An empty day is unknown, not zero.
- **Check:** Week with one empty day and one 0-kcal quick add (if allowed); tap bars.
- **Pass:** Empty day visibly different; tap opens that day; denominator stated.
- **Sources:** UX-FOUNDATION §3.7

#### VIZ-06 · Charts legible at 360 dp/200 %

**REC** · **Minor** · Report

**Rule.** Keep charts legible at 360 dp width and 200 % font: no overlapping labels, direct labels instead of a legend, localized short weekday names.

- **Why:** Small screens and large text collide in charts; WCAG reflow exempts charts from 2-D scrolling but not from legibility.
- **Check:** 360 dp, 200 %, ru-RU: open Report.
- **Pass:** No overlapped text; labels readable without a legend.
- **Sources:** [WCAG 2.2 SC 1.4.10 Reflow (AA)](https://www.w3.org/TR/WCAG22/#reflow); UX-FOUNDATION §3.7

#### VIZ-07 · Chart text equivalent

**PD** · **Major** · Report

**Rule.** Give every chart a text equivalent (the seven-day list under the weekly chart).

- **Why:** Screen-reader and low-vision users need the numbers; WCAG 1.1.1.
- **Check:** Open Report; check list below chart.
- **Pass:** List with each day's kcal and goal present.
- **Sources:** UX-FOUNDATION Impl. notes; [WCAG 2.2 SC 1.1.1 Non-text content (A)](https://www.w3.org/TR/WCAG22/#non-text-content)

### 2.18 ONB — Onboarding and first run (7)

#### ONB-01 · One welcome screen, then log

**PD** · **Blocker** · Onboarding

**Rule.** Show one Welcome screen (purpose, no account, free with no ads, language and units, Start, 'Restore from a backup'), then the Diary with the first-log card: no sign-up, quiz, goal setup, permission prompt or paywall before the first log.

- **Why:** Most abandonment happens at or before the first log; NN/g advises avoiding onboarding and login walls; the category averages ~36 onboarding screens.
- **Check:** Fresh install; count screens and prompts until the first log is possible.
- **Pass:** Exactly one screen before the Diary; zero prompts.
- **Sources:** UX-FOUNDATION §5.1; [NN/g: Mobile-app onboarding†](https://www.nngroup.com/articles/mobile-app-onboarding/); [NN/g: Login walls†](https://www.nngroup.com/articles/login-walls/); ['The Eatery' cohort 2014†](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4004142/)

#### ONB-02 · First-log card with 3 routes

**PD** · **Major** · Onboarding

**Rule.** Offer Search, Scan a barcode and Just the calories on the first-log card, with search opening Add food with the keyboard up.

- **Why:** All three routes reach a saved entry within the P0 budgets.
- **Check:** Fresh install: try each card action.
- **Pass:** Each reaches a saved entry; search opens with keyboard.
- **Sources:** UX-FOUNDATION §5.1

#### ONB-03 · Optional goal after first log

**PD** · **Major** · Onboarding

**Rule.** Offer an optional kcal goal once, right after the first entry, with an empty field and hint, where Skip removes the card and the summary then shows 'Set a goal'.

- **Why:** Goal after first value, not before; no body data to suggest a number.
- **Check:** Save first entry; skip; check summary; repeat and save a goal.
- **Pass:** Card appears once; skip works; 'Set a goal' line present.
- **Sources:** UX-FOUNDATION §5.1; UX-FOUNDATION §3.1

#### ONB-04 · Device-derived language/units on Welcome

**PD** · **Minor** · Onboarding

**Rule.** Default language and units from the device on Welcome and let both be changed there.

- **Why:** Most users need no change; RU users in the US can switch.
- **Check:** Device en-US and ru-RU fresh installs.
- **Pass:** Defaults match device; both editable on Welcome.
- **Sources:** UX-FOUNDATION §5.1

#### ONB-05 · Contextual one-time hints only

**STD** + **PD** · **Minor** · Onboarding

**Rule.** Use contextual first-use hints only where they apply (dry/cooked switch, pot step, scan disclosure), dismissible and shown once; no multi-screen tutorial.

- **Why:** NN/g: tutorials didn't improve task performance; help in context does.
- **Check:** First paired food, first recipe, first scan; repeat each.
- **Pass:** Hint once each; dismissible; no tutorial carousel.
- **Sources:** [NN/g: Onboarding tutorials†](https://www.nngroup.com/articles/onboarding-tutorials/); UX-FOUNDATION §5.1

#### ONB-06 · Time to first log < 60 s (target)

**PD** · **Minor** · Onboarding

**Rule.** Keep median time to first log under 60 s for a tester who knows what they ate (stopwatch in moderated sessions).

- **Why:** Time to first log is the product's key speed goal; the target is a starting guess.
- **Check:** Moderated sessions with screen recording and consent; 5+ testers.
- **Pass:** Median < 60 s, or the target is revised with data.
- **Sources:** UX-FOUNDATION §5.1

#### ONB-07 · Restore paths skip/preview correctly

**PD** · **Major** · Onboarding

**Rule.** Skip Welcome when Android restored the data on reinstall, and show the backup's date and entry count when restoring from Welcome.

- **Why:** Zero-step restore is the point of Auto Backup.
- **Check:** Back up, uninstall, reinstall with restore; also restore a file from Welcome.
- **Pass:** Diary opens directly after system restore; file restore previews date/count.
- **Sources:** UX-FOUNDATION §5.1; UX-FOUNDATION §6.5

### 2.19 PRF — Performance and stability (5)

#### PRF-01 · Startup within vitals thresholds

**STD** · **Major** · All screens

**Rule.** Keep cold start (time to initial display) under 2 s on a mid-range device and well under the 5 s Android vitals 'excessive' threshold on a low-end one.

- **Why:** Core quality asks for feedback after 2 s; vitals flags cold starts ≥5 s, warm ≥2 s, hot ≥1.5 s.
- **Check:** `adb shell am start -S -W <pkg>/.MainActivity` ×10 on low-end and mid devices; read TotalTime.
- **Pass:** Median <2 s mid-range, <5 s low-end; warm <2 s; hot <1.5 s.
- **Sources:** [Android vitals: startup time](https://developer.android.com/google/play/vitals/launch-time); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### PRF-02 · No frozen frames in core flows

**STD** · **Major** · All screens

**Rule.** Render without frozen frames (>700 ms) in Diary scroll, day swipe, sheet open, search typing and the scanner, aiming at 16 ms frames.

- **Why:** Core quality Rendering_Performance; frozen frames feel stuck.
- **Check:** Release build; Profile GPU Rendering on; `adb shell dumpsys gfxinfo <pkg>` after each flow.
- **Pass:** 0 frozen frames; janky frames a small minority.
- **Sources:** [Slow rendering / frozen frames](https://developer.android.com/topic/performance/vitals/render); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### PRF-03 · No crashes/ANRs; StrictMode clean

**STD** · **Blocker** · All screens

**Rule.** Ship with no crashes or ANRs in core flows and the pre-launch report, and no disk or network work on the main thread (StrictMode clean).

- **Why:** Core quality Stability_ANR and StrictMode_Compliance.
- **Check:** Pre-launch report; debug build with StrictMode penaltyLog through all flows.
- **Pass:** No crashes/ANRs; no StrictMode violations from app code.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

#### PRF-04 · Log → totals < 1 s

**STD** · **Major** · Diary

**Rule.** Update totals within 1 s of Log (local write) and show pressed feedback within 0.1 s.

- **Why:** NN/g limits for direct manipulation and flow.
- **Check:** Screen-record at 60 fps; measure tap → updated total.
- **Pass:** <1 s on a mid-range device.
- **Sources:** [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/)

#### PRF-05 · SplashScreen API; no long services

**STD** · **Minor** · All screens

**Rule.** Use the SplashScreen API without an extra splash activity or artificial delay, and keep background work minimal (alarms for reminders, WorkManager for backups, no long-running services).

- **Why:** Custom splash screens add startup time; core quality asks to avoid unnecessary background services.
- **Check:** Inspect manifest and startup trace; `adb shell dumpsys activity services <pkg>`.
- **Pass:** One launcher activity using SplashScreen; no persistent services.
- **Sources:** [App startup time (TTID/TTFD, SplashScreen)](https://developer.android.com/topic/performance/vitals/launch-time); [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)

### 2.20 COA — Coach and student (16)

#### COA-01 · Invite consent: least default, preview, equal buttons

**PD** · **Blocker** · Coach screens

**Rule.** Show the student, before anything is shared: the coach's name, the access choices Nothing / Daily totals / Full diary (+ recipes) with the least preselected, 'See exactly what <coach> will get' built from real data, plain bullets on encryption and the server, and equal 'Not now' / 'Start sharing'.

- **Why:** Preselected broad sharing and unequal buttons are named dark patterns; a preview makes consent informed.
- **Check:** Open an invite as a student with a few days logged; tap preview at each level.
- **Pass:** Least option selected; preview matches level; buttons equal.
- **Sources:** UX-FOUNDATION §3.11; [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf); [Apple Health sharing (granular)†](https://www.apple.com/newsroom/2021/06/apple-advances-personal-health-by-introducing-secure-sharing-and-new-insights/)

#### COA-02 · Separate, specific sharing consent

**LAW** + **REC** · **Major** · Coach screens

**Rule.** Ask for sharing consent separately from any other consent (not bundled with terms, sync or coach mode), stating data categories, purpose, recipient and how to withdraw.

- **Why:** WA MHMDA requires sharing consent separate from collection consent with these disclosures; applicability to an E2E app is unsettled, so treat it as the bar.
- **Check:** Read the invite screen; look for bundled checkboxes.
- **Pass:** Four disclosures present; no bundled consent.
- **Sources:** [WA MHMDA consent, RCW 19.373.030](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373.030); [EDPB Guidelines 03/2022 deceptive design†](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf)

#### COA-03 · Revoke as easy as grant, consequences stated

**PD** · **Major** · Coach screens

**Rule.** Let the student narrow or stop sharing from More › Coach and sharing in no more steps than granting, and say what happens to data already shared ('Maria's app deletes it when it next connects; we can't remove copies she made').

- **Why:** Withdrawal as easy as consent; say what stopping does and does not do.
- **Check:** Count steps to grant and to stop; read the result message.
- **Pass:** Stop ≤ grant steps; message covers both points.
- **Sources:** UX-FOUNDATION §3.11; UX-FOUNDATION §6.4; [GDPR Art. 7(3)†](https://gdpr-info.eu/art-7-gdpr/)

#### COA-04 · Access level visible; tabs explain

**PD** · **Major** · Coach screens

**Rule.** Show each student's access level on the list row and detail, and keep disallowed tabs visible with an explanation instead of empty or broken views.

- **Why:** The coach must understand why data is missing.
- **Check:** Coach with students at each level; open each tab.
- **Pass:** Level shown; explanations instead of empty tabs.
- **Sources:** UX-FOUNDATION §3.8; UX-FOUNDATION §3.9

#### COA-05 · Coach can't nag for access

**PD** · **Major** · Coach screens

**Rule.** Allow at most one 'ask for more access' request that the student can dismiss for good; no repeated prompts.

- **Why:** Repeated requests to share more are a named deceptive pattern.
- **Check:** As coach, request more access twice; as student dismiss.
- **Pass:** Second request blocked after permanent dismissal.
- **Sources:** UX-FOUNDATION §6.4; [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf)

#### COA-06 · Student list: factual flag first, search

**PD** · **Major** · Coach screens

**Rule.** List students with 'No entries for 2+ days' first (flag icon + text), filter by name as the coach types, show pending invites with date and revoked students as 'Stopped sharing on <date>'; remove a student only with a message that their data is deleted from this phone.

- **Why:** One factual flag keeps 30+ students manageable without ranking people.
- **Check:** Coach with 34 test students in mixed states; search; remove one.
- **Pass:** Order, flags, states and removal message as stated.
- **Sources:** UX-FOUNDATION §3.8; UX-FOUNDATION §3.9

#### COA-07 · No traffic-light rating of students

**PD** · **Blocker** · Coach screens

**Rule.** Use the same neutral bars for students as for oneself: no compliance scores, red/yellow/green or traffic-light ranking of people's eating.

- **Why:** Common in coach tools; harmful for the same reasons as red intake.
- **Check:** Inspect list, detail, plan comparison.
- **Pass:** No colour-ranked intake or compliance score.
- **Sources:** UX-FOUNDATION §3.8; UX-FOUNDATION §4.3

#### COA-08 · Coach flows scale to 30+

**PD** · **Major** · Coach screens

**Rule.** Keep the coach workflow fast at 30+ students: one tap to a flagged student, search after one character, smooth scrolling.

- **Why:** 30+ students is the main coach case.
- **Check:** Seed 50 students; time C1, C3, C10; profile scrolling.
- **Pass:** C1 = 1 tap; search filters from the first character; no frozen frames.
- **Sources:** UX-FOUNDATION Constraints; UX-FOUNDATION §1.3

#### COA-09 · Coach edits gated, attributed, revertible

**REC** · **Blocker** · Coach screens

**Rule.** Allow a coach to edit a student's diary only under an access level that explicitly includes editing, chosen by the student; attribute every coach change on the entry ('Added by Maria · Dec 5'), tell the student in-app, and let the student revert it.

- **Why:** The product brief includes coach editing with permission while UX-FOUNDATION assumed view-only; silent edits to someone's health record undermine autonomy and trust.
- **Check:** As coach without edit level: try to edit (blocked). With it: add/change an entry; as student check the label, notice and revert.
- **Pass:** Edit gated by level; attribution visible; revert works.
- **Sources:** UX-FOUNDATION §9 (Q6); [EDPB Guidelines 03/2022 deceptive design†](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf); [WA My Health My Data Act, RCW 19.373.010](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373.010)

#### COA-10 · No silent overwrite in sync

**REC** · **Major** · Coach screens

**Rule.** Never silently overwrite concurrent coach and student changes made offline: keep a visible change history on the entry or surface the conflict, even if sync uses last-write-wins underneath.

- **Why:** Last-write-wins is common but discards one side's change without telling anyone.
- **Check:** Both phones offline; both edit the same entry; reconnect.
- **Pass:** Both users can see what changed and by whom; nothing lost silently.
- **Sources:** [Build an offline-first app](https://developer.android.com/topic/architecture/data-layer/offline-first)

#### COA-11 · Plan draft/sent states

**PD** · **Major** · Coach screens

**Rule.** Keep draft and sent plans separate and visible ('Sent Dec 5, 18:02 · received' / 'waiting for Anna's phone'); editing a sent plan makes a new draft and nothing reaches students until Send.

- **Why:** Coaches need to know what students actually have.
- **Check:** Create, send, edit, resend a plan with the student offline then online.
- **Pass:** States update correctly; student sees only sent versions.
- **Sources:** UX-FOUNDATION §3.10

#### COA-12 · Copy via menu; add by default; snapshot templates

**PD** · **Major** · Coach screens

**Rule.** Start copy/paste of meals and days from a menu or long-press, default paste to 'Add to them' with Replace explicit, and treat templates as snapshots.

- **Why:** Single-pointer alternative to drag; per-student adjustments must not be overwritten.
- **Check:** Copy Tuesday to Wed/Thu in a plan; edit a template after assigning.
- **Pass:** Menu path exists; Add is default; assigned plans unchanged by template edit.
- **Sources:** UX-FOUNDATION §3.10; [Everfit copy/paste meal plans†](https://help.everfit.io/en/articles/10032081-structured-meal-plan-copy-and-paste-meal-day-week); [WCAG 2.2 SC 2.5.7 Dragging movements (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html)

#### COA-13 · Live plan totals

**PD** · **Major** · Coach screens

**Rule.** Keep the day target and the planned total visible and updating on every edit in the plan editor.

- **Why:** Live totals are the core feedback while planning.
- **Check:** Add, edit and remove items; scroll the day.
- **Pass:** Totals visible (sticky) and correct after each change.
- **Sources:** UX-FOUNDATION §3.10

#### COA-14 · QR/link invites with safety copy

**PD** · **Major** · Coach screens

**Rule.** Show invites as a large QR with a shareable link alternative and pending state, warn 'Only scan a code shown on your own device' when linking devices, and state that a post-loss invite is a new connection to confirm with the coach outside the app.

- **Why:** Malicious QR linking is a known attack [S]; after a coach loses keys the app cannot prove identity.
- **Check:** Create an invite; share the link; open device linking; simulate coach phone loss and re-invite.
- **Pass:** Link alternative works; warnings present.
- **Sources:** UX-FOUNDATION §6.5; [Signal linked-device flow†](https://signal.org/blog/a-synchronized-start-for-linked-devices/)

#### COA-15 · Coach-set goals read-only, explained

**PD** · **Minor** · Coach screens

**Rule.** Show coach-set goals read-only to the student with 'Set by your coach in the current plan' and a link to the plan.

- **Why:** Avoids conflicting edits and explains why goals can't change.
- **Check:** Student with a coach plan opens Goals.
- **Pass:** Fields read-only with the explanation and link.
- **Sources:** UX-FOUNDATION §3.6

#### COA-16 · Plan items distinct; 'Ate as planned' undoable

**PD** · **Major** · Diary

**Rule.** Make planned items visibly distinct from logged entries without relying on colour ('Plan:' label, outline style), with 'Ate as planned' logging the meal as one action with one Undo, plus Edit and Skip.

- **Why:** Students must never mistake a plan for a log; one-tap adherence must be reversible.
- **Check:** Student day with a plan: grayscale view; Ate as planned → Undo.
- **Pass:** Distinct in grayscale; one Undo removes all items of that action.
- **Sources:** UX-FOUNDATION §3.1; UX-FOUNDATION §3.11; [WCAG 2.2 SC 1.4.1 Use of colour (A)†](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html)

### 2.21 STO — Store policy and listing (7)

#### STO-01 · Health declaration + medical disclaimer

**LAW** · **Blocker** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Complete the Health apps declaration, link the privacy policy in-app, state in the store description that the app 'is not a medical device and does not diagnose, treat, cure, or prevent any medical condition', and remind users to consult a professional for medical advice (About).

- **Why:** Google Play Health apps policy.
- **Check:** Check Play Console App content, the listing text, and About.
- **Pass:** All four present.
- **Sources:** [Google Play Health apps policy](https://support.google.com/googleplay/android-developer/answer/16679511)

#### STO-02 · Data safety matches traffic

**LAW** · **Blocker** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Make the Data safety form match observed behaviour: search and barcode queries to our server, optional coach/sync messaging, Android Auto Backup, user-initiated crash reports.

- **Why:** A Data safety answer contradicted by traffic is a policy violation and a false claim.
- **Check:** Compare the form with the traffic capture from PRV checks.
- **Pass:** Every observed flow is declared or explicitly exempt (on-device or E2E unreadable by us).
- **Sources:** [Google Play Data safety†](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en); UX-FOUNDATION §6.6

#### STO-03 · Deletion path for any server identity

**LAW** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** If a server identity could count as an account, provide in-app deletion and a web deletion route, and label turning features off as deletion.

- **Why:** Google Play's account-deletion rule; whether a key-pair mailbox identity counts is not stated.
- **Check:** Look for the in-app path and the web URL in the listing.
- **Pass:** Both exist, or a documented decision that no account exists.
- **Sources:** [Google Play account deletion†](https://support.google.com/googleplay/android-developer/answer/13327111); UX-FOUNDATION §6.6

#### STO-04 · Honest store assets

**LAW** · **Major** · Settings, goals, privacy, backup, export, crash viewer

**Rule.** Use store screenshots and video that show the real current UI on Android devices only, including tablet and foldable screenshots if large-screen support is claimed.

- **Why:** Core quality Play_Misleading_Content and Play_Device_References; adaptive guidance on screenshots.
- **Check:** Compare listing assets with the current build.
- **Pass:** Assets match; no non-Android devices.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Adaptive app quality overview](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality)

#### STO-05 · Latest targetSdk verified

**STD** · **Major** · All screens

**Rule.** Target the latest SDK Google Play requires and verify behaviour on the newest Android (edge-to-edge, predictive back, 200 % font, notification permission).

- **Why:** Core quality Target_SDK_Version and Android_Platform_Compatibility.
- **Check:** Check build.gradle targetSdk; run core flows on the latest Android release.
- **Pass:** Target current; no regressions on latest OS.
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Android 16 behaviour changes†](https://developer.android.com/about/versions/16/behavior-changes-16)

#### STO-06 · Minimal permissions

**STD** · **Major** · All screens

**Rule.** Request only camera and notification permissions (no storage, location, contacts or exact alarm); use the system file picker for backup folders and photo picker for any images.

- **Why:** Core quality Minimize_Permissions; exact alarms unnecessary for reminders.
- **Check:** `aapt2 dump permissions <apk>` or the merged manifest.
- **Pass:** Only CAMERA, POST_NOTIFICATIONS and normal permissions (INTERNET, RECEIVE_BOOT_COMPLETED…).
- **Sources:** [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality); [Exact alarms denied by default (Android 14)†](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)

#### STO-07 · Free/no-ads/no-account claims true

**LAW** · **Major** · Onboarding

**Rule.** Keep 'free', 'no ads' and 'no account' true in every build and listing: no in-app purchases, ad SDKs or required sign-in.

- **Why:** The FTC lists designs that induce false beliefs; the category's common pattern is paywalling basics.
- **Check:** Check listing, onboarding text, dependencies and Play Console monetization.
- **Pass:** Claims hold.
- **Sources:** [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf); UX-FOUNDATION §7

## 3. Conflicts and judgement calls

Each item names the tension, the decision this rulebook audits against, and who should decide if that is wrong. The last column lists the affected rules.

| # | Conflict | What the sources say | Audit position | Rules |
|---|---|---|---|---|
| 1 | **Swipe-to-delete convention vs. swipe = change day** | Swipe-to-delete on rows is a common Android list convention; UXF gives horizontal swipe on the diary to day navigation. | **Resolved by the owner (24 Dec 2026):** no swipe-to-delete anywhere; the swipe only changes the day; delete is a trash button per row plus multi-select, with Undo. UX-FOUNDATION §3.1 is updated. | NAV-07, ACC-04, FBK-01 |
| 2 | **Search autofocus vs. keyboard closed on open** | Search-first apps usually focus the field; UXF keeps the keyboard closed when Recent has items, because repeats are most entries. Neither choice has a published A/B test. | Audit against UXF and keep it on the UXF open-questions list. Revisit if usability tests show people tapping into the field first. | SRC-01 |
| 3 | **"Calories left" vs. "eaten" framing** | No research settles which framing is safer or more useful. | User choice (ETH-12). The default is a product call. When values are unknown, show "up to N left". | ETH-12 |
| 4 | **Rings (category convention) vs. bars** | Competitors use rings; perception research favours length and position (Cleveland & McGill; Skau & Kosara; Few's bullet graphs). | Bars with a goal mark. A ring finding is a Major deviation, not a matter of taste. | VIZ-01, VIZ-03 |
| 5 | **Red when over goal vs. neutral display** | Red/green is near-universal in the category. Eikey 2021 reports guilt and shame from red and reward from green among users with ED behaviours. | Neutral styling is a Blocker rule. The `error` colour is reserved for errors. | ETH-01, COL-06 |
| 6 | **Minimum-calorie warnings vs. ED evidence** | Some apps warn below about 1,200 kcal as a safety measure. ED research reports that such warnings are read as targets, and the app has no body data to judge "low". | No warnings (ETH-06). This rulebook adds a passive support resource (ETH-08, REC). Whether to show any neutral resource line in context is still an open UXF question. | ETH-06, ETH-08 |
| 7 | **"Not now" vs. CPPA symmetry** | California's 2024-02 advisory (seen as a snippet) calls "Yes / Ask me later" asymmetrical, because the user cannot say no for good. UXF uses "Not now / Start sharing". | Allowed only if "Not now" is final: no re-prompt unless the user starts it, and equal visual weight. Otherwise it is a Major finding. | PRV-07, COA-01, COA-05 |
| 8 | **Android Auto Backup vs. "stays on this phone"** | Auto Backup copies app data to the user's Google account (end-to-end encrypted only with a screen lock). UXF keeps it on for safety and changes the claim to "this phone and your phone's own backup". | Keep Auto Backup on and disclose it. Any absolute "never leaves your phone" claim is a Blocker (PRV-05). Turning Auto Backup off is a product decision with a data-loss cost. | PRV-11, PRV-05 |
| 9 | **Undo vs. confirmation (WCAG 3.3.4)** | WCAG 3.3.4 accepts reversible, checked or confirmed. NN/g warns that routine confirmations become reflexive. | Undo for routine actions; a specific confirmation only for irreversible ones (restore, removing a student, turning off server features). | FBK-01, FBK-06, CMP-03 |
| 10 | **Snackbar timeout vs. WCAG 2.2.1** | Compose snackbars dismiss after a few seconds; WCAG requires adjustable timing. | Respect the accessibility timeout and keep Undo in the entry sheet for 5 minutes, so the snackbar is never the only route. | FBK-03, FBK-02 |
| 11 | **M3 Expressive vs. restraint** | Google reports faster spotting of key elements with expressive design, but also says it is not for every app and won't fix basic usability; some users prefer calmer designs. | Standard motion and shapes; no celebrations. Expressive moments only where they help find something, never as a reward for eating less. | CMP-05 |
| 12 | **Quantity-neutral counts vs. natural plurals** | Microsoft's Russian style guide recommends neutral forms ("Скопировано: 2"); English readers prefer "Copied 2 entries". | Neutral form for counts in short status messages in both languages, as UXF decided; full plurals elsewhere. | L10N-02 |
| 13 | **Google code scanner vs. own CameraX/ML Kit scanner** | Google's code scanner needs no camera permission but depends on Play services and allows no custom overlay, torch control or continuous scanning. A CameraX scanner needs the permission. | UXF assumes an in-app scanner, so camera permission rules apply. If the team switches to the Google scanner, CAM-01 and CAM-02 become partly not applicable and CAM-07 becomes impossible. Product owner decides. | CAM-01, CAM-02, CAM-07 |
| 14 | **48 dp vs. WCAG 24 px** | WCAG 2.5.8 sets a floor of 24×24 CSS px; Android's Core app quality asks for 48 dp. | Audit at 48 dp (Blocker below 24 dp, Major between 24 and 48 dp). | ACC-01 |
| 15 | **Data safety "not collected" vs. Washington MHMDA's broad "sharing"** | Play exempts data that is processed only on the device or encrypted end to end so the developer can't read it. MHMDA defines consumer health data and sharing broadly. Whether relaying encrypted messages counts as sharing is unsettled. | Declare search and barcode queries honestly. Treat MHMDA consent requirements as the bar for the coach feature (COA-02). Legal review is needed; this is not legal advice. | STO-02, COA-02 |
| 16 | **Week start from region vs. app language** | CLDR ties week start to region. A US user with the app in Russian expects a Sunday start; Android 14 lets users override it. | Region and Android regional preference win, never the app language. | L10N-05 |
| 17 | **Coach editing (brief) vs. view-only (UXF)** | UXF §9 Q6 assumed view-only plus plans. | **Resolved by the owner (S5-03):** "Can edit my diary" permission, needs Full diary, off by default, attributed ("Added by Maria"), Undo of their changes; mutual relations allowed. Audit against COA-09/COA-10; UX-FOUNDATION §3.11 and §9 need the same update. | COA-09, COA-10 |
| 18 | **Streaks increase engagement vs. harm** | Streaks raise short-term engagement; a broken streak lowers later engagement (Silverman & Barasch 2023), and gamified restriction is an ED risk. | No streaks (Blocker). Consistency is shown only as a count. | ETH-02 |
| 19 | **Exact vs. inexact alarms** | Users may expect reminders at the minute. Exact alarms are denied by default on Android 14 and need a special permission. | Inexact alarms with "around 13:00" wording. Requesting the exact-alarm permission is a finding. | NTF-05, STO-06 |
| 20 | **No "verified" badge vs. user trust** | Competitors show verified ticks. UXF uses source labels because all generic foods are USDA and a tick would add nothing. | Audit against source labels. A verified badge would itself be a finding, unless the data model changes. | SRC-05 |
| 21 | **Continuous scanning** | Faster for shopping bags, but no published evidence, and it risks double logs. | Audit as a hypothesis (Minor). Validate in usability tests before calling it a requirement. | CAM-07 |
| 22 | **Line length on tablets vs. filling the window** | Core quality asks for 45–75 characters per line; adaptive quality asks for no letterboxing. | Constrain text columns and sheets (LAY-07) while backgrounds and lists fill the window (LAY-04). Both must pass. | LAY-07, LAY-04 |
| 23 | **Age audience** | Calorie tracking carries extra risk for teenagers, and Play's Families rules apply if the app targets children. UXF does not set an age audience. | Not a rule yet. The product owner should set the target audience in Play Console (18+ is advised) and confirm that nothing in the store listing appeals to children. UNVERIFIED as a requirement. | — |
| 24 | **Very low goals** | Accepting any goal respects autonomy; a 600 kcal goal may signal risk. | No warning or blocking (ETH-06); the passive resource (ETH-08) is the only mitigation. Open UXF question. | ETH-06, ETH-08 |
| 25 | **Unverified technical claims** | How TalkBack reads "g" and "kcal" was not found in any source. The Material barcode pattern page could not be read (snippet only). Whether a bare barcode is personal data is unsettled. | The rules use the safe option in each case: full unit words, "move closer" guidance marked REC, and disclosure before networked lookups. | ACC-05, CAM-08, PRV-03 |


## 4. Appendix — all rules by screen

Every rule appears exactly once, under its primary screen. 'All screens' rules are cross-cutting sweeps; run them on every screen in the matrix. B = Blocker, M = Major, m = Minor, P = Polish.

### All screens (68)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| NAV-01 | M | STD + PD | 4 (5) destinations, bar→rail, order fixed |
| NAV-02 | B | STD | Back works everywhere, no dead or exiting back |
| NAV-03 | M | STD | Predictive back preview works; no blanket interceptors |
| NAV-04 | B | STD | No input loss on back/rotate/kill |
| NAV-08 | B | STD | Tap alternative to every swipe/long-press/drag |
| LAY-01 | B | STD | Edge-to-edge without overlaps |
| LAY-02 | m | STD | Correct bar scrims/protection |
| LAY-03 | m | STD | Nav bar stays visible on scroll |
| LAY-04 | M | STD | No letterboxing or orientation lock |
| LAY-05 | B | STD | State survives config changes |
| LAY-07 | m | STD | 45–75 char lines; sheets ≤640 dp |
| LAY-08 | M | STD | Forms work in split-screen with IME |
| LAY-09 | m | STD | Hardware keyboard and mouse work |
| TYP-01 | B | STD | 200 % font: nothing clipped |
| TYP-02 | m | STD | No sp padding; sp line heights |
| TYP-03 | M | PD | Tabular, right-aligned numbers |
| TYP-04 | P | PD | Decided type roles |
| TYP-05 | m | PD | Inter everywhere, no fallback glyphs |
| TYP-06 | m | REC | No float artefacts; sane precision |
| COL-01 | B | STD | Text contrast 4.5:1 both themes |
| COL-02 | M | STD | Graphics/state contrast 3:1 |
| COL-03 | B | STD | Colour never the only cue |
| COL-04 | M | STD | Full light/dark via roles |
| COL-06 | B | PD | Error colour never marks food/intake |
| COL-07 | m | PD | Fixed, labelled macro palette |
| CMP-01 | m | STD | Material components, not look-alikes |
| CMP-02 | M | STD + PD | One snackbar, one action, above FAB |
| CMP-03 | M | STD | Dialogs: specific labels, stated consequence |
| CMP-05 | m | PD | Standard motion, no celebrations |
| CMP-06 | M | STD | Works with animations off |
| FRM-01 | B | STD | Persistent labels + units |
| FRM-06 | M | STD | Inline, textual, fixable errors |
| FRM-07 | M | STD | Errors keep input |
| FRM-09 | M | STD | Paste allowed everywhere |
| FRM-10 | M | STD | No redundant entry |
| FBK-03 | M | STD | Snackbar honours a11y timeout |
| FBK-04 | M | STD | Status messages announced |
| FBK-05 | M | STD | Immediate tap feedback; progress >1 s |
| STA-01 | M | STD + PD | Designed empty states everywhere |
| STA-04 | m | STD | Indicator matches duration |
| ACC-01 | B | STD | 48 dp targets |
| ACC-02 | B | STD | Icon controls have localized labels |
| ACC-03 | B | STD | Core flows with TalkBack only |
| ACC-05 | M | PD | Units spoken as words |
| ACC-07 | m | STD | Headings and pane titles |
| ACC-08 | M | STD | Logical focus order and return |
| ACC-09 | M | STD | Role/state on custom controls |
| ACC-10 | M | STD | Switch Access / keyboard operable |
| ACC-11 | M | STD | Focus never hidden |
| ACC-12 | M | STD | No 2-D scrolling at large text |
| ACC-13 | M | STD + LAW | No time-limited decisions |
| ACC-15 | m | STD | Automated a11y checks clean |
| L10N-01 | B | STD | All strings localized; expansion-safe |
| L10N-02 | M | STD | Correct RU plurals or neutral counts |
| L10N-03 | M | STD | Locale number formats, NBSP before units |
| L10N-04 | M | STD | Locale dates; system 12/24 h |
| L10N-07 | m | PD | One macro order per language |
| L10N-09 | M | STD | Flexible widths, no abbreviations |
| L10N-10 | m | PD | Copy style EN/RU |
| PRV-01 | B | PD | No SDKs; only search/scan traffic |
| PRV-05 | B | PD + LAW | Privacy claims literally true |
| ETH-05 | M | PD | Neutral wording (banned list) |
| PRF-01 | M | STD | Startup within vitals thresholds |
| PRF-02 | M | STD | No frozen frames in core flows |
| PRF-03 | B | STD | No crashes/ANRs; StrictMode clean |
| PRF-05 | m | STD | SplashScreen API; no long services |
| STO-05 | M | STD | Latest targetSdk verified |
| STO-06 | M | STD | Minimal permissions |

### Diary (21)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| NAV-05 | M | STD + PD | Short gap restores; after midnight opens today |
| NAV-06 | M | PD | One 'Add food' FAB, scan in top bar, sheet over full-screen add |
| NAV-07 | M | PD | Swipe = change day only; delete by the row's trash button or multi-select, with Undo |
| LAY-10 | M | PD | Trailing amount ≤⅓ row, wraps at 200 % |
| LOG-03 | M | PD | Meal preselected by time |
| LOG-08 | B | PD | Unknown = '–', totals 'at least' |
| LOG-12 | M | PD | Copy entry/meal/day with Undo |
| FBK-01 | M | STD + PD | Undo for reversible, confirm irreversible |
| FBK-02 | M | PD | Undo in snackbar + 5 min in sheet |
| FBK-06 | M | STD | Bulk actions show count, undo as one |
| STA-02 | M | PD | No offline banner on local screens |
| STA-03 | M | STD | Local data instantly, no spinners |
| ACC-04 | M | PD | Rows merged + custom actions |
| ETH-01 | B | PD | Neutral over/under goal |
| ETH-09 | M | PD | Lite mode offered once, neutrally |
| ETH-10 | M | PD | No comment after a gap |
| VIZ-01 | M | PD + STD | Linear bars with goal mark, no rings |
| VIZ-02 | M | PD | Number first, bar second |
| VIZ-03 | M | PD | Bars render >100 % |
| PRF-04 | M | STD | Log → totals < 1 s |
| COA-16 | M | PD | Plan items distinct; 'Ate as planned' undoable |

### Add food / search (14)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| CMP-04 | M | STD | Tabs scroll, labels never truncated |
| SRC-01 | M | PD | Keyboard closed when Recent has items |
| SRC-02 | M | PD | Stay in search, Done (n) |
| SRC-03 | M | PD | Result groups and raw/cooked on page one |
| SRC-04 | B | PD | Raw/dry/cooked chip on results |
| SRC-05 | m | PD | Informative rows; source on sheet |
| SRC-06 | M | STD | Typo/ё/bilingual tolerant search |
| SRC-07 | M | STD + PD | No-results offers scan/label/quick add |
| SRC-08 | M | STD | Local results instant; network non-blocking |
| SRC-09 | B | PD | Offline-only search sends nothing |
| LOG-01 | M | PD | Row '+' = one-tap repeat |
| LOG-02 | m | PD | Within action budgets (targets) |
| LOG-13 | M | PD | Quick add kcal-only |
| ETH-04 | B | PD | No food judgements |

### Amount sheet (9)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| FRM-02 | M | STD | Numeric keyboards for numbers |
| FRM-03 | B | PD | Both decimal separators accepted |
| FRM-04 | M | PD | Amount preselected, typing replaces |
| FRM-05 | M | STD | Type exact values; no sliders |
| LOG-04 | B | PD | Dry/cooked switch with sourced factor |
| LOG-05 | M | PD | No-factor state and range check |
| LOG-06 | M | PD | Consistent sheet defaults |
| LOG-07 | M | PD | ml for volume; no guessed density |
| LOG-11 | M | PD | Recipe portion units + cooking named |

### Scanner and label entry (13)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| FRM-08 | M | PD | Warn on implausible, block impossible |
| FRM-11 | M | PD | Label form mirrors the printed label |
| STA-05 | M | PD | Network errors: cause + next step |
| PRV-03 | M | PD + LAW | Just-in-time disclosure of network lookups |
| CAM-01 | B | STD | Camera permission in context |
| CAM-02 | B | STD | Denied camera → settings + manual entry |
| CAM-03 | M | PD | Auto-detect, feedback, torch, manual |
| CAM-04 | M | STD | Correct preview; camera handoff |
| CAM-05 | M | PD | Not found → add from label, found next time |
| CAM-06 | M | PD | Implausible data flagged |
| CAM-07 | m | PD | Continuous scanning (hypothesis) |
| CAM-08 | m | REC | Scanning hints when detection struggles |
| CAM-09 | M | PD | Manual barcode entry robust |

### Recipes (2)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| LOG-09 | M | PD | Visible pot subtraction, tare check |
| LOG-10 | M | PD | Cooking banner; no silent draft loss |

### Report (9)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| ACC-06 | M | PD | Charts/bars have semantics + text equivalent |
| L10N-05 | M | PD | Week start from region/preference |
| ETH-02 | B | PD | No streaks or gamification |
| ETH-03 | B | PD | No verdicts, projections, weight or BMI |
| ETH-11 | M | PD | Partial days OK; honest averages |
| VIZ-04 | M | STD | Bars from zero, labelled goal line |
| VIZ-05 | M | PD | Empty ≠ zero; tappable bars |
| VIZ-06 | m | REC | Charts legible at 360 dp/200 % |
| VIZ-07 | M | PD | Chart text equivalent |

### Settings, goals, privacy, backup, export, crash viewer (26)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| NAV-09 | m | PD | More rows show live state |
| COL-05 | m | PD | Static default; dynamic optional; macros fixed |
| CMP-07 | m | STD | System Sharesheet for sharing |
| FRM-12 | M | PD | Goals optional, informational sum, no prefill |
| STA-08 | M | PD | Background failures as status, not pop-ups |
| STA-09 | B | PD | Restore previews; failure changes nothing |
| STA-10 | M | REC | Database download: size, progress, cancel |
| STA-11 | M | PD | Crash report: local, user-shared |
| ACC-14 | M | STD | Phrase entry: paste, autocomplete, precise error |
| L10N-06 | M | PD | g/oz, exact conversion |
| L10N-08 | M | PD | In-app language synced with per-app language |
| PRV-02 | B | PD | Offline-only = zero requests |
| PRV-04 | M | PD | Privacy screen reflects current state |
| PRV-09 | M | PD + LAW | Turn-off as easy as turn-on, labelled deletion |
| PRV-10 | M | LAW | In-app policy + source links |
| PRV-12 | M | PD | Off-phone copy offered; risk stated |
| PRV-13 | M | STD | No personal data in logs |
| PRV-14 | M | PD | Recovery phrase: named, coach-only, confirmed |
| ETH-06 | M | PD | No low-calorie warnings |
| ETH-07 | M | PD | User-typed goals only |
| ETH-08 | M | REC | Passive ED support resource |
| ETH-12 | m | PD | Left/eaten choice, 'up to' when incomplete |
| STO-01 | B | LAW | Health declaration + medical disclaimer |
| STO-02 | B | LAW | Data safety matches traffic |
| STO-03 | M | LAW | Deletion path for any server identity |
| STO-04 | M | LAW | Honest store assets |

### Coach screens (21)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| LAY-06 | m | PD | List-detail / two panes at expanded width |
| STA-06 | M | PD | Queued sends visible and automatic |
| STA-07 | M | PD | Remote data shows its age |
| PRV-06 | B | LAW | Consent only by affirmative action |
| PRV-07 | M | LAW | Symmetric consent; decline sticks |
| PRV-08 | M | PD | Server sees / cannot see |
| COA-01 | B | PD | Invite consent: least default, preview, equal buttons |
| COA-02 | M | LAW + REC | Separate, specific sharing consent |
| COA-03 | M | PD | Revoke as easy as grant, consequences stated |
| COA-04 | M | PD | Access level visible; tabs explain |
| COA-05 | M | PD | Coach can't nag for access |
| COA-06 | M | PD | Student list: factual flag first, search |
| COA-07 | B | PD | No traffic-light rating of students |
| COA-08 | M | PD | Coach flows scale to 30+ |
| COA-09 | B | REC | Coach edits gated, attributed, revertible |
| COA-10 | M | REC | No silent overwrite in sync |
| COA-11 | M | PD | Plan draft/sent states |
| COA-12 | M | PD | Copy via menu; add by default; snapshot templates |
| COA-13 | M | PD | Live plan totals |
| COA-14 | M | PD | QR/link invites with safety copy |
| COA-15 | m | PD | Coach-set goals read-only, explained |

### Onboarding (9)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| PRV-11 | M | PD | Auto Backup disclosed and within 25 MB |
| ONB-01 | B | PD | One welcome screen, then log |
| ONB-02 | M | PD | First-log card with 3 routes |
| ONB-03 | M | PD | Optional goal after first log |
| ONB-04 | m | PD | Device-derived language/units on Welcome |
| ONB-05 | m | STD + PD | Contextual one-time hints only |
| ONB-06 | m | PD | Time to first log < 60 s (target) |
| ONB-07 | M | PD | Restore paths skip/preview correctly |
| STO-07 | M | LAW | Free/no-ads/no-account claims true |

### Notifications (8)

| ID | Sev | Tag | One-line check |
|---|---|---|---|
| NTF-01 | M | STD + PD | Ask notification permission on first reminder |
| NTF-02 | B | STD | No re-engagement/promo notifications |
| NTF-03 | M | PD | Neutral meal-question text |
| NTF-04 | M | PD | Skip if logged; clear stale |
| NTF-05 | M | PD | Inexact, re-registered reminders |
| NTF-06 | M | STD | Channels per type, modest importance |
| NTF-07 | M | STD | Notification opens related screen; timeouts |
| NTF-08 | M | STD | Nothing sensitive on lock screen |

### Sources index

- ['The Eatery' cohort 2014†](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC4004142/)
- [21 CFR 101.9 (US label)†](https://www.law.cornell.edu/cfr/text/21/101.9)
- [Adaptive app quality overview](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality)
- [Adaptive app quality, Tier 3](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3)
- [Akgul et al. USENIX Sec 2021†](https://www.usenix.org/system/files/sec21-akgul.pdf)
- [ANAD Eating Disorders Helpline](https://anad.org/get-support/eating-disorders-helpline/)
- [Android 14 features (font scaling, regional prefs)](https://developer.android.com/about/versions/14/features)
- [Android 16 behaviour changes†](https://developer.android.com/about/versions/16/behavior-changes-16)
- [Android colour guide†](https://developer.android.com/design/ui/mobile/guides/styles/color)
- [Android Core app quality](https://developer.android.com/docs/quality-guidelines/core-app-quality)
- [Android vitals: startup time](https://developer.android.com/google/play/vitals/launch-time)
- [App startup time (TTID/TTFD, SplashScreen)](https://developer.android.com/topic/performance/vitals/launch-time)
- [Apple Health sharing (granular)†](https://www.apple.com/newsroom/2021/06/apple-advances-personal-health-by-introducing-secure-sharing-and-new-insights/)
- [Auto Backup†](https://developer.android.com/identity/data/autobackup)
- [Bailey et al. SOUPS 2021 (Signal PIN)†](https://usenix.org/system/files/soups2021-bailey.pdf)
- [Build adaptive navigation†](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation)
- [Build an offline-first app](https://developer.android.com/topic/architecture/data-layer/offline-first)
- [Cal. Code Regs. tit. 11 §7004 [S]](https://law.cornell.edu/regulations/california/11-CCR-7004)
- [Canonical layouts†](https://developer.android.com/develop/ui/compose/layouts/adaptive/canonical-layouts)
- [CLDR plural rules†](https://www.unicode.org/cldr/charts/latest/supplemental/language_plural_rules.html)
- [CLDR ru number symbols†](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-numbers-full/main/ru/numbers.json)
- [CLDR week data†](https://raw.githubusercontent.com/unicode-org/cldr-json/main/cldr-json/cldr-core/supplemental/weekData.json)
- [Cleveland & McGill 1985†](https://web.cs.dal.ca/~sbrooks/csci4166-6406/seminars/readings/Cleveland_GraphicalPerception_Science85.pdf)
- [Compose accessibility defaults (48 dp)](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)
- [Compose KeyboardType†](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/input/KeyboardType)
- [Compose Multiplatform resources (plurals)†](https://kotlinlang.org/docs/multiplatform/compose-multiplatform-resources-usage.html)
- [Compose previews (@PreviewFontScales)†](https://developer.android.com/develop/ui/compose/tooling/previews)
- [Compose progress indicators†](https://developer.android.com/develop/ui/compose/components/progress)
- [Compose semantics†](https://developer.android.com/develop/ui/compose/accessibility/semantics)
- [Compose snackbar](https://developer.android.com/develop/ui/compose/components/snackbar)
- [Compose system bars](https://developer.android.com/develop/ui/compose/system/system-bars)
- [Cordeiro et al. CHI 2015†](https://pmc.ncbi.nlm.nih.gov/articles/PMC4755274/)
- [CPPA enforcement advisory 2024-02 (symmetry) [S]](https://www.cppa.ca.gov/pdf/enfadvisory202402.pdf)
- [Datawrapper: bars start at zero](https://www.datawrapper.de/academy/why-our-column-and-bar-charts-start-at-zero)
- [DateFormat.is24HourFormat (API ref, not re-read)](https://developer.android.com/reference/android/text/format/DateFormat)
- [Edge-to-edge design](https://developer.android.com/design/ui/mobile/guides/layout-and-content/edge-to-edge)
- [EDPB Guidelines 03/2022 deceptive design†](https://www.edpb.europa.eu/system/files/2023-02/edpb_03-2022_guidelines_on_deceptive_design_patterns_in_social_media_platform_interfaces_v2_en_0.pdf)
- [Eikey 2021, BJPsych Open (ED and diet apps)](https://pmc.ncbi.nlm.nih.gov/articles/PMC8485346/)
- [Everfit copy/paste meal plans†](https://help.everfit.io/en/articles/10032081-structured-meal-plan-copy-and-paste-meal-day-week)
- [Exact alarms denied by default (Android 14)†](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)
- [FDA metric equivalents†](https://www.fda.gov/regulatory-information/search-fda-guidance-documents/guidance-industry-guidelines-determining-metric-equivalents-household-measures)
- [Few: Bullet graph spec†](https://www.perceptualedge.com/articles/misc/Bullet_Graph_Design_Spec.pdf)
- [FTC 2022 'Bringing Dark Patterns to Light'](https://www.ftc.gov/system/files/ftc_gov/pdf/P214800%20Dark%20Patterns%20Report%209.14.2022%20-%20FINAL.pdf)
- [GDPR Art. 7(3)†](https://gdpr-info.eu/art-7-gdpr/)
- [Google Design: Expressive Material research](https://design.google/library/expressive-material-design-google-research)
- [Google Play account deletion†](https://support.google.com/googleplay/android-developer/answer/13327111)
- [Google Play Data safety†](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en)
- [Google Play Health apps policy](https://support.google.com/googleplay/android-developer/answer/16679511)
- [Google Play User Data policy](https://support.google.com/googleplay/android-developer/answer/10144311)
- [Google style: inclusive documentation†](https://developers.google.com/style/inclusive-documentation)
- [Google style: units of measure†](https://developers.google.com/style/units-of-measure)
- [JMIR 2020 MyFitnessPal validation†](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC7641788/)
- [Laing et al. 2014 (logging tedium)†](https://pmc.ncbi.nlm.nih.gov/articles/PMC4422872)
- [Layout and navigation patterns†](https://developer.android.com/design/ui/mobile/guides/layout-and-content/layout-and-nav-patterns)
- [Levinson et al. 2017, MyFitnessPal in ED](https://pubmed.ncbi.nlm.nih.gov/28843591/)
- [MacroFactor logging speed index 2025 (vendor)†](https://macrofactor.com/fastest-food-logger-2025/)
- [MacroFactor: adherence-neutral†](https://macrofactor.com/adherence-neutral/)
- [Mai et al. SOUPS 2020 (seed phrase backup)†](https://www.usenix.org/system/files/soups2020-mai.pdf)
- [Material (M2) barcode scanning pattern [S]](https://m2.material.io/design/machine-learning/barcode-scanning.html)
- [Material 3 in Compose (type scale)†](https://developer.android.com/develop/ui/compose/designsystems/material3)
- [Microsoft Russian style guide†](https://download.microsoft.com/download/c/8/a/c8ab1532-a15d-4f94-96c2-9740bc230757/rus-rus-StyleGuide.pdf)
- [ML Kit barcode scanning (Android)](https://developers.google.com/ml-kit/vision/barcode-scanning/android)
- [MotionScheme source†](https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt)
- [NN/g: Confirmation dialogs](https://www.nngroup.com/articles/confirmation-dialog/)
- [NN/g: Dashboards, preattentive†](https://www.nngroup.com/articles/dashboards-preattentive/)
- [NN/g: Empty states](https://www.nngroup.com/articles/empty-state-interface-design/)
- [NN/g: Error-message guidelines†](https://www.nngroup.com/articles/error-message-guidelines/)
- [NN/g: Login walls†](https://www.nngroup.com/articles/login-walls/)
- [NN/g: Mobile input checklist](https://www.nngroup.com/articles/mobile-input-checklist/)
- [NN/g: Mobile-app onboarding†](https://www.nngroup.com/articles/mobile-app-onboarding/)
- [NN/g: Onboarding tutorials†](https://www.nngroup.com/articles/onboarding-tutorials/)
- [NN/g: Permission requests†](https://www.nngroup.com/articles/permission-requests/)
- [NN/g: Response times, 3 limits](https://www.nngroup.com/articles/response-times-3-important-limits/)
- [NN/g: Skeleton screens](https://www.nngroup.com/articles/skeleton-screens/)
- [NN/g: Sliders†](https://www.nngroup.com/articles/gui-slider-controls/)
- [NN/g: Steppers†](https://www.nngroup.com/articles/input-steppers/)
- [Notification runtime permission](https://developer.android.com/develop/ui/views/notifications/notification-permission)
- [Notifications design guide](https://developer.android.com/design/ui/mobile/guides/home-screen/notifications)
- [Per-app language preferences†](https://developer.android.com/guide/topics/resources/app-languages)
- [Predictive back design](https://developer.android.com/design/ui/mobile/guides/patterns/predictive-back)
- [Predictive back setup (Compose)†](https://developer.android.com/develop/ui/compose/system/predictive-back-setup)
- [Principles for improving app accessibility](https://developer.android.com/guide/topics/ui/accessibility/principles)
- [Pseudolocales†](https://developer.android.com/guide/topics/resources/pseudolocales)
- [Schaub et al. SOUPS 2015 (just-in-time notices)†](https://www.usenix.org/system/files/conference/soups2015/soups15-paper-schaub.pdf)
- [Schedule alarms†](https://developer.android.com/develop/background-work/services/alarms/schedule)
- [Signal linked-device flow†](https://signal.org/blog/a-synchronized-start-for-linked-devices/)
- [Silverman & Barasch 2023, broken streaks](https://www.colorado.edu/business/faculty-research/2023/04/19/or-track-how-broken-streaks-affect-consumer-decisions)
- [Simpson & Mazzeo 2017, calorie tracking and ED](https://pubmed.ncbi.nlm.nih.gov/28214452/)
- [Skau & Kosara 2016†](https://media.eagereyes.org/papers/2016/Skau-EuroVis-2016.pdf)
- [Slow rendering / frozen frames](https://developer.android.com/topic/performance/vitals/render)
- [Snowball Russian stemmer (ё/е)†](https://snowballstem.org/algorithms/russian/stemmer.html)
- [Stransky et al. SOUPS 2021 (encryption wording)†](https://www.usenix.org/system/files/soups2021-stransky.pdf)
- [TextStyle fontFeatureSettings†](https://developer.android.com/reference/kotlin/androidx/compose/ui/text/TextStyle)
- [USDA DRI calculator†](https://www.nal.usda.gov/human-nutrition-and-food-safety/dri-calculator)
- [W3C WCAG2Mobile draft note (2025)](https://www.w3.org/TR/wcag2mobile-22/)
- [W3C: text size in translation†](https://www.w3.org/International/articles/article-text-size)
- [WA MHMDA consent, RCW 19.373.030](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373.030)
- [WA My Health My Data Act, RCW 19.373.010](https://app.leg.wa.gov/RCW/default.aspx?cite=19.373.010)
- [WCAG 2.2 SC 1.1.1 Non-text content (A)](https://www.w3.org/TR/WCAG22/#non-text-content)
- [WCAG 2.2 SC 1.3.4 Orientation (AA)](https://www.w3.org/TR/WCAG22/#orientation)
- [WCAG 2.2 SC 1.4.1 Use of colour (A)†](https://www.w3.org/WAI/WCAG22/Understanding/use-of-color.html)
- [WCAG 2.2 SC 1.4.10 Reflow (AA)](https://www.w3.org/TR/WCAG22/#reflow)
- [WCAG 2.2 SC 1.4.11 Non-text contrast (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/non-text-contrast)
- [WCAG 2.2 SC 1.4.3 Contrast (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/contrast-minimum.html)
- [WCAG 2.2 SC 1.4.4 Resize text (AA)](https://www.w3.org/TR/WCAG22/#resize-text)
- [WCAG 2.2 SC 2.2.1 Timing adjustable (A)](https://www.w3.org/TR/WCAG22/#timing-adjustable)
- [WCAG 2.2 SC 2.2.2 Pause, stop, hide (A)](https://www.w3.org/TR/WCAG22/#pause-stop-hide)
- [WCAG 2.2 SC 2.3.3 Animation from interactions (AAA)](https://www.w3.org/TR/WCAG22/#animation-from-interactions)
- [WCAG 2.2 SC 2.4.11 Focus not obscured (AA)](https://www.w3.org/TR/WCAG22/#focus-not-obscured-minimum)
- [WCAG 2.2 SC 2.4.3 Focus order (A)](https://www.w3.org/TR/WCAG22/#focus-order)
- [WCAG 2.2 SC 2.5.7 Dragging movements (AA)†](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements.html)
- [WCAG 2.2 SC 2.5.8 Target size minimum (AA)](https://www.w3.org/TR/WCAG22/#target-size-minimum)
- [WCAG 2.2 SC 3.3.1 Error identification (A)](https://www.w3.org/TR/WCAG22/#error-identification)
- [WCAG 2.2 SC 3.3.2 Labels or instructions (A)](https://www.w3.org/TR/WCAG22/#labels-or-instructions)
- [WCAG 2.2 SC 3.3.3 Error suggestion (AA)](https://www.w3.org/TR/WCAG22/#error-suggestion)
- [WCAG 2.2 SC 3.3.4 Error prevention (AA)](https://www.w3.org/TR/WCAG22/#error-prevention-legal-financial-data)
- [WCAG 2.2 SC 3.3.7 Redundant entry (A)](https://www.w3.org/TR/WCAG22/#redundant-entry)
- [WCAG 2.2 SC 3.3.8 Accessible authentication (AA)](https://www.w3.org/WAI/WCAG22/Understanding/accessible-authentication-minimum.html)
- [WCAG 2.2 SC 4.1.2 Name, role, value (A)](https://www.w3.org/TR/WCAG22/#name-role-value)
- [WCAG 2.2 SC 4.1.3 Status messages (AA)](https://www.w3.org/TR/WCAG22/#status-messages)
- [web.dev offline UX†](https://web.dev/articles/offline-ux-design-guidelines)
- [Zhang et al. PoPETs 2022 (privacy labels)†](https://www.petsymposium.org/popets/2022/popets-2022-0106.pdf)
