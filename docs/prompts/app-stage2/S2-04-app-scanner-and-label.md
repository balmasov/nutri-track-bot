# S2-04 — App: barcode scanner and "Add from label"

> Repo: `nutri-track-bot`, app in `nutri-track-app/`. Base branch: `mobile-app` (with S2-02 and S2-03 merged).
> Feature branch, PR into `mobile-app`. Read `CLAUDE.md`, `nutri-track-app/README.md`,
> `nutri-track-app/docs/UI-CONVENTIONS.md` and **`nutri-track-app/docs/ux/UX-FOUNDATION.md` §3.4 (Scanner), §3.3
> (Amount sheet), §5.3 (Errors and offline), §6.2** first. Domain to reuse: `shared/barcode` (`BarcodeLookupService`,
> `UserProductService`), `shared/label/LabelInputs`, `food/model/Gtin` (normalization, UPC-E), `Plausibility`.

## Important change to the UX document

UX §3.4 was written when the app called Open Food Facts directly. Since S2-02 the app talks **only to our server**.
Wherever the UX text says "sends the barcode number to Open Food Facts", use: "To find this product, the app sends the
barcode number to the NutriTrack server. Nothing else is sent." Wherever it says "lookup turned off in Privacy", use
the offline-only mode from More → Food databases. Update the UX document accordingly in this PR.

## Scope (UX backlog P0 for Scanner, plus "keep scanner open" and implausible-data P1 items)

- **Entry points:** Scan button in Add food (now visible), in the recipe ingredient picker, and a "Scan" action on
  the no-results state.
- **Camera:** CameraX + ML Kit barcode scanning on Android (bundled model, no Google Play services download if
  possible — check and document the choice), behind an `expect`/`actual` or interface so `commonMain` stays clean;
  iOS stub. Formats: EAN-13, EAN-8, UPC-A, UPC-E. Automatic detection (no shutter), accept a code only when read twice
  in a row; torch toggle; "123" to type the barcode.
- **Permission:** asked on first open after one line of in-app explanation; denied state = "Camera is off for this
  app" + button to system settings + "Type the barcode" (works without the camera).
- **First-scan notice** (inline, once) about the server lookup (text above). Not shown when the code is found on the
  phone, and never in offline-only mode.
- **Lookup order** (already implemented in S2-02): phone (`food_barcode`, own products, cached OFF) → our server
  (online mode) → not found. Cache server answers locally.
- **Result** slides up as the amount sheet: product name, brand; units = label serving, package, g/oz (P0 "label
  servings and package as units"); live values; meal and date; **Log** → snackbar "Logged · Undo"; **the scanner
  stays open** for the next product.
- **States:** Not found ("We couldn't find 0 12345 67890 5." → **Add from label** / Scan again); Server unreachable
  ("Couldn't reach the server. You can add this product from its label now, or try again later."); Offline-only mode
  ("The app is offline-only. Add this product from its label, or switch to online search in Food databases.");
  Implausible data ("These values look wrong" → Enter from label / Use anyway), using `Plausibility`.
- **Add from label** (UX §3.4): name; serving size (accepts "1/4 cup (40g)", "8 fl oz", "30 g"); values per serving or
  per 100 g (default by locale: EN serving, RU 100 g); four values in **label order for the locale** (US: calories,
  fat, carbs, protein; RU: белки, жиры, углеводы, ккал); non-blocking Atwater mismatch warning ("These numbers add up
  to 104 kcal, the label says 120. Check the values, or save as they are."); **Save and log**. Saved on the phone only
  (`UserProductService`, `food_barcode_user`); the next scan of that code finds it with no network call.
- Typed barcodes: 8, 12 or 13 digits; 8 digits tried as EAN-8, then UPC-E → UPC-A (existing `Gtin`).

## Rules

- No network in offline-only mode; the only host is our server.
- Numbers only from the server/pack data or what the user typed; `null` stays `null`.
- EN and RU strings, TalkBack labels (camera view, torch, results), large-font layouts.

## Tests

- `shared`: lookup states mapping (found local / found remote / not found / unreachable / offline-only /
  implausible), first-scan notice shown once and only for a network lookup, typed-code normalization, label input
  parsing for both locales and units, Atwater warning thresholds, saved product found on the next lookup.
- `composeApp`: scanner state machine (permission, denied, scanning, result, states), add-from-label form logic.
- Manual on a real Android phone (the emulator camera is not enough): scan 3 US products (one FDC Branded, one only in
  OFF, one unknown → add from label → scan again finds it), torch, denied permission → type the code, airplane mode,
  offline-only mode. Screenshots into `nutri-track-app/docs/screenshots/stage2/`.

## Acceptance criteria

- Scanning a US product logs it in two taps; the scanner stays open for the next one.
- An unknown product is added from its label once and found offline afterwards.
- No requests to any host other than our server; none in offline-only mode.
- CI green.
