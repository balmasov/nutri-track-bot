# S3-02: Overnight run on the real phone: test every open issue, fix what fails, then continue with P1

This is a long, unattended run. I'm asleep. The phone (Pixel 10) is plugged in over USB with USB debugging allowed,
the screen set to stay awake while charging and no screen lock. **Do not ask me anything and do not wait for an
answer.** Keep working until every phase below is done or you truly can't go on.

## Ground rules

- **Notes:** one file, `nutri-track-app/docs/S3-02-NOTES.md`, starting with a "Morning summary": PR links, CI
  state, a table of every check from #32 and #39 with its result, what I must do by hand, and open questions sorted
  by importance. Update it after every phase, so it is useful even if the night ends early. When something is
  unclear, pick what fits UX-FOUNDATION and the existing code, write "Decided: X, because Y. Confirm or change." and
  go on.
- **Git:**
  - Never push to `master` or `mobile-app` directly and never force-push.
  - The only merge allowed tonight is #34 (phase 0). Every other PR stays open.
  - Fixes and features go into PRs into `mobile-app`, stacked one on another, with a merge commit when merged later.
- **Done means:**
  - The full app CI passes locally with 0 skipped tests, and the PR CI is green.
  - The fix is checked on the phone.
  - A Maven/Gradle 429 or a timeout is not a failure: wait a few minutes and rerun.
- **The phone is mine, so be careful with it:**
  - Never uninstall the app and never clear its data. Its diary is the migration test data.
  - Before the first test, make a backup in the app (More → Backup and export), pull the file to the computer with
    `adb pull` and keep it outside the repo.
  - Touch no other app. Never send, share or upload anything through my accounts (Gmail, Drive, messengers). For
    every Share test, save to a file or stop at the share sheet and take a screenshot.
  - Do not reboot the phone: after a reboot it needs my PIN. Leave the reboot checks for the morning.
  - Put back every system setting you change (language, font size, airplane mode, TalkBack, notification
    permission, camera permission) when the check is done. List them in the notes as "restored".
  - Keep the screen on with `adb shell svc power stayon usb`. If the phone disconnects, wait and retry with
    `adb wait-for-device`, and meanwhile do the work that needs no phone (CI, code, emulator).
- **Drive the phone through adb:**
  - Tap with `input tap`, type with `input text`, and find elements with `uiautomator dump`.
  - Take screenshots with `exec-out screencap -p` and save them to `nutri-track-app/docs/screenshots/stage3/`,
    continuing the numbering.
  - TalkBack can't be heard: check the labels in the accessibility tree and mark "heard by ear" as a hand check.
- **What can't be done without me goes into the notes as a numbered morning check:**
  - anything that needs the camera pointed at a real product;
  - a reboot;
  - opening a file in Excel or Google Sheets;
  - the real bot in Telegram.
  The scanner can still be tested tonight through "123" (typing the barcode) and through `adb` broadcasts or test
  hooks that already exist. Don't add test-only hooks to the release build.

## Phase 0: server (merge #34)

1. I approve merging PR #34 into `master`; the bot change (label products in ml lose their gram portion) is
   accepted. Merge it with the admin override if protection blocks it. The deploy step will fail as before (no VPS).
   Then merge `master` into `mobile-app` through a PR (only if anything app-side changed; otherwise skip and say so).
2. Start a local server from `master` with the existing Postgres container `nutri-s204-pg`, on port 8080. Run
   `adb reverse tcp:8080 tcp:8080`. Build the app from `mobile-app` with
   `-PAPP_API_BASE_URL=http://127.0.0.1:8080`.
3. **Install over the current app with `adb install -r`.** Don't uninstall first: this runs migrations 5–7 on real
   data, and that is section 0 of #39.

## Phase 1: run every check in #39, then every check in #32 that is still open

- Go in the issues' order. For each check, record in the notes:
  - **pass** (with the screenshot number);
  - **fail** (what happened and what was expected, with a screenshot);
  - **morning** (needs me, and why).
- Do each section in RU, and in EN at 200 % font.
- In the issues, tick the checkboxes that passed (`gh issue edit` with the updated body). After each section, add one
  comment with the results and the screenshot names. Don't close the issues.
- Check 13 of #39 matters most: the first scan of the maple syrup barcode, found on the server, opens on "1 serving",
  never on grams. Use its barcode through "123", with the product not yet on the phone. To get it off the phone,
  delete it from My products or test with another FDC Branded ml product you find through the local server. Then
  find the same product again from the phone. Both must open on the same unit.
- Reminders can be tested for real tonight. Set them a few minutes ahead and wait for the notification
  (`dumpsys notification`). Test "skip if logged" too. Turn the test reminders off afterwards.
- Offline-only and airplane mode:
  - Turn airplane mode on and off with `adb shell cmd connectivity airplane-mode enable|disable`.
  - Remove `adb reverse` for those checks and put it back afterwards.
  - Compare the app's traffic with `dumpsys netstats` before and after.

## Phase 2: fix every failure from phase 1

- One PR per fix, or one per related group. Each gets a test that would have caught it.
- Recheck each fix on the phone: build, `install -r`, then rerun the failed check.
- In the notes, link every fixed check to its PR. Comment on the issue with the PR link.
- If a failure is in the server, its fix is a separate PR into `master`. Don't merge it.
- Also fix the stale "none merged" line in `S3-01-NOTES.md` in the first PR.

## Phase 3: the rest of P1 (only after phases 1 and 2)

- Take the remaining P1 items from UX-FOUNDATION 8.3 in this order, skipping what already exists:
  1. household portions (cup, tbsp) where the food data has them, on the amount sheet;
  2. the "These values look wrong" state for implausible Open Food Facts data, using the Atwater check that
     exists in `shared`, with no new nutrition constants;
  3. the Recipes tab in Add food;
  4. the debug option that pads strings to test Russian-length layouts;
  5. tablet layouts: a navigation rail and a two-pane diary with Add food.
- Same rules as before: one stacked PR each, emulator checks in RU and EN at 200 %, and a phone check where it makes
  sense.
- Record each finished item in the notes.

## Morning state

- The notes are pushed on the last branch, and every PR is open and green.
- #39 and #32 are updated with ticks and comments.
- Every phone setting is restored, and the app's test reminders are off.
- The local server and Postgres are left running, with `adb reverse` on.
- The morning checks are listed as numbered steps that take me as little time as possible, with the products I need
  in my hands.
