# UI conventions

Rules for everyone who builds screens in `nutri-track-app`. Read this before adding a screen. The foundation it
describes (theme, navigation shell, formatting, strings, components) is shared by all screens.

## Modules

| Module | What it is | What goes in |
|---|---|---|
| `shared` | KMP library, domain logic and the local database | No UI. Screens call `NutriCore`. |
| `composeApp` | KMP library with Compose Multiplatform | **All UI, in `commonMain`.** |
| `androidApp` | Thin Android application | `MainActivity` and the manifest. Nothing else. |

Write UI in `composeApp/src/commonMain`. Use `androidMain` only for something Android alone can do (camera,
permissions), behind an `expect`/`actual` or an interface, and say why in the PR. No `java.*` or `android.*` imports
in `commonMain`; `./gradlew :composeApp:compileCommonMainKotlinMetadata` fails if one slips in.

Local-first: the diary, recipes, goals and backups stay on the phone. The only network use is the food data, and
only through the domain: `NutriCore.foodSearch`, `cacheFood`, `barcodes` and `packs` talk to our server (nothing
else, and nothing at all in offline-only mode, see the README "Food data"). **UI code does not open network
connections** and contains no URLs of other hosts; `NoOtherHostsTest` in `shared` fails the build if it does.

## Package layout

Base package `com.nutritrack.app`, under `composeApp/src/commonMain/kotlin/com/nutritrack/app/`:

```
NutriApp.kt            the root composable            shared
ui/theme/              colours, type, NutriTheme      shared
ui/navigation/         shell, top-level destinations  shared
ui/format/             numbers, units, dates, input   shared
ui/components/         reusable components, previews  shared
ui/diary/              the Diary tab                  owned by the diary work
ui/recipes/            the Recipes tab                owned by the recipes work
ui/report/             the Report tab                 owned by the report work
ui/more/               the More tab (settings, …)     owned by the settings work
```

A feature that is not a tab of its own (add food, scanner, amount sheet) gets its own package next to these
(`ui/addfood/`, `ui/scanner/`) and is reached from a tab's navigation file.

Resources are in `composeApp/src/commonMain/composeResources/`: `values/strings.xml`, `values-ru/strings.xml`,
`drawable/`, `font/`. The generated accessor is `com.nutritrack.app.resources.Res`.

## Shared files: change only in a separate PR

Several people build screens at the same time. These files are shared; a change to them goes in its own small PR
into `mobile-app`, not inside a screen PR:

- everything in `ui/theme`, `ui/navigation`, `ui/format`, `ui/components`, and `NutriApp.kt`
- `gradle/libs.versions.toml`, every `build.gradle.kts`, `settings.gradle.kts`, `androidApp/`
- `shared/` (domain)
- this file

Two shared files are edited by every screen PR, **append-only**:

- `values/strings.xml` and `values-ru/strings.xml`: add your keys in a block under a comment with your feature's
  name, at the end of the file. Do not rename, reorder or reword existing keys.
- `composeResources/drawable/`: add new icons; do not change existing ones.

If you need a component twice in your own feature, keep it in your package. If a second feature needs it, move it
to `ui/components` in a separate PR.

## Adding a screen

1. Create the screen in your feature package: `ui/diary/DayScreen.kt` with `@Composable fun DayScreen(...)`.
2. Give the screen its own `Scaffold`. The shell draws edge to edge and does not pad content, so the scaffold's
   `innerPadding` is what keeps content clear of the status bar, the keyboard and the navigation bar:

   ```kotlin
   Scaffold(
       topBar = { NutriTopAppBar(title = stringResource(Res.string.nav_diary), onBack = onBack) },
       snackbarHost = { NutriSnackbarHost() },
       floatingActionButton = { /* at most one per screen */ },
   ) { innerPadding ->
       LazyColumn(contentPadding = innerPadding) { /* … */ }
   }
   ```

   `ui/navigation/PlaceholderScreen.kt` is the smallest example.
3. Add a route and register it in your tab's navigation file (`ui/diary/DiaryNavigation.kt`). Routes are
   `@Serializable` objects or data classes:

   ```kotlin
   @Serializable data class EntryDetail(val entryId: Long)

   fun NavGraphBuilder.diaryGraph(navController: NavHostController) {
       navigation<DiaryGraph>(startDestination = DiaryHome) {
           composable<DiaryHome> { DayScreen(onEntryClick = { navController.navigate(EntryDetail(it)) }) }
           composable<EntryDetail> { entry -> EntryScreen(entry.toRoute<EntryDetail>().entryId) }
       }
   }
   ```

   Screens take lambdas (`onEntryClick`), not the `NavHostController`. Only the navigation file knows routes.
4. Replace the `PlaceholderScreen` of your tab when its first real screen exists.
5. Add previews (see "Previews") and strings in both languages.

Each tab is a nested graph, so screens inside it keep the tab selected and each tab keeps its own back stack.

## Adding a top-level destination

Rare: the bar holds three to five destinations. The fifth, "Students", exists already and shows only with coach
mode on (`NutriApp(coachMode = true)`, `visibleDestinations`); its tab is `ui/students`. It is a
shared-file change, so a separate PR: add the graph route and an entry to `TopLevelDestination`
(`ui/navigation/TopLevelDestination.kt`), a label in both `strings.xml`, a 24 dp vector icon in `drawable/`, a
`<name>Graph()` function in the feature package, and one call in `NutriAppShell`.

`NavigationSuiteScaffold` shows a bar when the window's width or height is compact and a rail otherwise. Do not
build your own bar or rail.

## Theme

- Wrap nothing yourself: `NutriApp` already applies `NutriTheme`. Previews use `PreviewSurface { }`.
- The user's theme choice is `AppearanceSettings` (`ThemeMode` system / light / dark, and `dynamicColor` for
  wallpaper colours on Android 12+, off by default), passed to `NutriApp(appearance = …)` by whoever stores
  settings.
- Colours come from roles, never from literals: `MaterialTheme.colorScheme.surface`, not `Color(0xFF…)`.

  | Element | Role |
  |---|---|
  | Screen background | `surface` |
  | Summary card, meal sections | `surfaceContainerLow` |
  | Sheets | `surfaceContainer` (component default) |
  | FAB, primary buttons | `primary` / `primaryContainer` |
  | Filter chips, tabs | `secondaryContainer` |
  | Dividers | `outlineVariant` |
  | Invalid input, failed operation | `error`, and only these |

- **`error` never marks food.** Going over a goal is not an error: no red, no warning icon, no reward colour for
  staying under. Words are neutral: "over", "left", "logged".
- Macro colours: `NutriTheme.macroColors.protein / fat / carbs`. Only for that macro's bar or dot, always next to
  the macro's name, never for text.
- Type: use the Material styles from `MaterialTheme.typography` (font: bundled Inter).

  | Use | Style |
  |---|---|
  | The day's calorie number | `headlineMedium.tabular` |
  | Screen titles | `titleLarge` |
  | Meal headers, card titles | `titleMedium` |
  | Entry names, list rows | `bodyLarge` |
  | Amounts, kcal in rows, macro lines | `bodyMedium.tabular` |
  | Source labels, hints | `bodySmall` |
  | Chips, buttons, unit labels | `labelLarge` |

- Every number that sits in a column or changes in place uses `.tabular` (`ui/theme/Type.kt`) and is right-aligned.
- No fixed heights on anything that holds text, no fixed widths on buttons, chips or tabs, no `sp` for padding.
  Text wraps; it is never clipped or abbreviated to fit.
- Default shapes and standard motion. No celebration animations.

## Numbers, units and dates

Never build such text by hand: no `"$grams g"`, no `toString()` or `String.format` on a `Double`, no date
patterns. Use `LocalFormatters.current` (`ui/format/Formatters.kt`):

```kotlin
val format = LocalFormatters.current
format.kcal(1450.4)                         // "1,450"        ru: "1 450"
format.kcalWithUnit(1450.4)                 // "1,450 kcal"   ru: "1 450 ккал"
format.macroWithUnit(92.46)                 // "92.5 g"       ru: "92,5 г"
format.amountWithUnit(150.0, DisplayUnit.OZ) // "5.29 oz"     (amounts are stored in grams)
format.withUnit(number, symbol)             // joins with a no-break space
format.dates.shortDate(date)                // "Dec 5"        ru: "5 дек."
format.dates.longDate(date)                 // "December 5"   ru: "5 декабря"
format.dates.monthHeader(date)              // "December 2026" ru: "Декабрь 2026"
format.dates.dayTitle(date)                 // "Sat, Dec 5"   ru: "сб, 5 дек."
format.dates.spokenDate(date)               // "Saturday, December 5" ru: "суббота, 5 декабря" (screen readers)
format.dates.weekDays()                     // Sunday first in English, Monday first in Russian
format.dates.weekContaining(date)           // the seven dates of that week, in the same order
format.dates.time(time)                     // "1:05 PM"      ru: "13:05"
```

- An unknown value (`null`) is shown as "–", never as 0. Pass the nullable value through; do not `?: 0.0`.
- A nutrient below 0 is shown as 0 (USDA "carbohydrate by difference" can be slightly negative): `kcal`, `macro`
  and their `…WithUnit` forms do it through `shownNutrient`. Never clamp stored values or diary snapshots.
- Formats follow the UI language (English or Russian), not the device region.
- Typed numbers: `AmountParser.parse(text)` accepts "," and "." in every language and returns `null` for
  anything that is not a number. For an amount of food use `AmountField`, which does this already.
- In a view model or other non-composable code, take a `Formatters` as a parameter; it is a plain class.
- The pure classes are unit-tested in `composeApp/src/commonTest`. New formatting rules get tests there.

## Strings

- Every user-visible text is a string resource, in **both** `values/strings.xml` and `values-ru/strings.xml`.
  `StringResourcesTest` fails when the two files differ in keys or placeholders. No hard-coded text in
  composables, including content descriptions. (Sample data in previews is the exception.)
- Keys: `feature_what`, lower snake case: `diary_add_food`, `recipes_empty_title`.
- Placeholders are `%1$s` and `%1$d` only. Numbers are formatted in code and passed in as strings:
  `stringResource(Res.string.progress_left, format.kcal(550.0))`.
- On screen, units are symbols and need no plural: "150 g", "250 ккал" (`format.amountWithUnit`).
- A number and its unit are joined with a no-break space. In code `format.withUnit` does it; in XML write
  `%1$s&#160;grams`.
- Counted words use `<plurals>` with every category of the language: `one`, `other` in English; `one`, `few`,
  `many`, `other` in Russian. Compose plurals take whole numbers only. For a value that can be a decimal, add a
  `<name>_fraction` string as well (Russian: the genitive singular, «1,5 грамма») and choose between them the way
  `spokenQuantity` in `ui/format/SpokenUnits.kt` does.
- Where a plural is awkward, use quantity-neutral wording: "Foods: 12" / «Продуктов: 12».
- Macro order: Protein, Fat, Carbs in English; Белки, Жиры, Углеводы in Russian. One order per language everywhere.
- English: sentence case, second person, numerals, no blame, no judgment words ("cheat", "bad", "burn off").
- Russian: «вы» in lower case; sentence case; buttons as infinitives («Сохранить», «Добавить»); no gendered
  past tense about the user («Добавлено», not «Вы добавили»); «Не удалось…» for failures, no exclamation marks;
  quotation marks «»; no full stop at the end of a label.

## Components

All in `ui/components`. Each file has previews that show the intended use.

| Component | Use it for | Notes |
|---|---|---|
| `GoalProgressBar` | A bar against a goal: calories, one macro | `value` may be `null`. Over the goal it rescales and stripes the excess; do not add colours or icons for that state. Pass `contentDescription` in full words. |
| `GoalProgressRow` | Label + numbers + bar | You pass the formatted texts (`progress_of_goal`, `progress_left`, `progress_over`). One row per macro; no stacked bars, no rings. |
| `NutriListRow` | Diary entries, search results, recipes, settings rows | `value` / `valueSupporting` are right-aligned tabular numbers. Read as one item by screen readers. |
| `RowActionButton` | The "+", bin or menu button of a row | 48 dp target. Every swipe or long-press action must also be available through it or a menu. |
| `AmountField` + `rememberAmountFieldState` | Typing an amount | Decimal keyboard, "," and ".". Read `state.grams(unit)`; `null` means not a valid number yet. |
| `rememberUndoSnackbar()` | "Logged · Undo" after every logging action | `if (undo.show(message)) { /* undo it */ }`. One at a time. Needs `NutriSnackbarHost()` in the screen's `Scaffold`. |
| `NutriTopAppBar`, `TopBarAction` | Every screen's top bar | Back button only when `onBack` is given (not on a tab's first screen). An action always has a spoken label. |
| `ScanBarcodeAction` | The Diary's scan icon | Goes straight to the scanner (UX 2.2). |
| `PrimaryActionFab`, `AddFoodFab` | The one FAB of a screen | Extended with a label; `expanded = false` shrinks it to the icon. |
| `DatabaseBusyBanner` | "Updating the food database — new entries will appear in a few seconds", above every screen | Placed once, by `NutriAppShell`, while `PacksState.changingFoods` is true (a pack is imported or removed and writes wait for it). It takes the status bar's space; the screens below get that inset as consumed. Screens do not show it themselves. Announced as a live region. |
| `DateNavigationTitle` | "‹ Sat, Dec 5 ›" in the Diary's top bar | Arrows labelled with the day they lead to; tap the date for the calendar; announced as a live region. The screen owns the swipe and the date picker. |
| `WeekStrip` | The week under the Diary's top bar | Starts on the language's first day; a dot plus spoken "has entries". |
| `spokenQuantity`, `spokenAmount` | Units as words for screen readers | "92 grams" / «92 грамма». Not for on-screen text. |
| `NutriSheet` | Every bottom sheet | Material's sheet with a column that scrolls and keeps clear of the keyboard; while the keyboard is up, Back only hides it. A bare `ModalBottomSheet` fails `LayoutConventionsTest`. |

Use the Material 3 component for everything else (tabs, chips, dialogs, date picker) with its defaults. Tab rows are
the scrollable ones (`PrimaryScrollableTabRow`, `SecondaryScrollableTabRow`): a fixed row breaks a label in the middle
of the word at 200 % font size (`LayoutConventionsTest`).

## Accessibility

- Touch targets are at least 48 × 48 dp, also where the icon is 24 dp (`IconButton` does this). A row of a list or dialog
  that can be tapped has `heightIn(min = 48.dp)`; padding alone is not enough. `AccessibilityTest` checks both.
- Colour is never the only signal. A number or a word always carries the value.
- A hand-drawn element has no semantics until you add them. Describe it in full words with units spelled out.
- A row is one item for a screen reader: `NutriListRow` merges its texts; do the same for custom rows.
- Every swipe, drag or long press has a visible single-tap alternative.
- Check each screen in Russian at 200 % font size: text may wrap to more lines, nothing is cut off.

## Previews

Every component and screen has a private preview function with `@FoundationPreviews`
(`ui/components/FoundationPreviews.kt`): light, dark, Russian, Russian at 200 % font size.

```kotlin
@FoundationPreviews
@Composable
private fun DayScreenPreview() = PreviewSurface { DayScreen(state = sampleState, onEntryClick = {}) }
```

Make screens previewable: the screen composable takes state and lambdas; a thin wrapper connects it to its
view model.

## Build and checks

```sh
cd nutri-track-app
./gradlew :androidApp:assembleDebug                      # the app
./gradlew :composeApp:testAndroidHostTest :shared:jvmTest # all tests
./gradlew :composeApp:compileCommonMainKotlinMetadata    # proves commonMain is common code
./gradlew :androidApp:installDebug                       # onto a running emulator or device
```

All of these pass before a PR is opened. PRs go into `mobile-app`; nobody pushes to `mobile-app` or `master`
directly.
