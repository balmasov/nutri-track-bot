# S5-02: Never a dead end: offer the databases in place, then look up Open Food Facts directly as a last resort

Base: `mobile-app`. One PR per part, stacked, into `mobile-app`; server or CI changes in a PR into `master`. Don't
merge anything. Work without asking me. Record decisions in `nutri-track-app/docs/S5-02-NOTES.md` as "Decided: X,
because Y. Confirm or change.", and put a morning summary with PR links, CI state, hand tests and open questions at
the top. Same phone, disk and clean-up rules as S5-01. Use only our app and the system Settings app on the phone, and
remove Docker data and emulator snapshots when done.

## The problem

Today, when a product is not on the phone and our server can't be reached, search and the scanner say "Couldn't
reach the server" and stop. The user doesn't know that downloadable databases exist, or where to find them.

## The owner's rule, which decides everything below

The order of lookups, for search by name and for barcodes alike:

1. **On the phone:**
   - the user's own products;
   - the basic USDA foods;
   - any downloaded pack (Branded, Open Food Facts US);
   - the cache of foods used before.
2. **Our server**, in online mode, as today.
3. **Our server is unreachable** (a network error, a timeout or a 5xx, not "not found"), and the packs that would
   answer this lookup are not on the phone: **offer to download the databases right there**, in a bottom sheet:
   - one checkbox per database, with its size and what it adds:
     - USDA Branded: US packaged foods with barcodes;
     - Open Food Facts US: store brands;
   - "Download" and "Not now", with equal weight;
   - a "Wi-Fi only" switch, on by default;
   - and the download starts at once, with the progress visible.
   The user never has to find a menu. The same sheet also appears once, unasked, on the first scan when no barcode
   pack is on the phone.
4. **The user chose "Not now", or the download can't start:** look the product up **directly in Open Food Facts**
   from the phone, so the app still works. Only in this case, and never in offline-only mode.

"Not found" from our server is a real answer: it does not lead to step 4. The scanner then offers Add from label as
today.

## Part 1: basic foods always on the phone

- If the basic USDA pack (about 1.3 MB) is not bundled in the APK yet, bundle it. Then search finds everyday foods
  right after installing, with no network.
- The weekly update replaces it as a normal pack.
- State the APK size before and after.

## Part 2: a download source that works when our server is down

The offer in step 3 is useless if the packs come only from the server that is down.

- **Packs:**
  - Build the packs weekly in GitHub Actions, with the existing pack builder and the existing data sources, and
    publish them, with the manifest, as assets of a GitHub Release (a rolling tag, for example `packs-latest`, plus
    a dated tag kept for 4 weeks).
  - Our server stays the first source. The app falls back to the release only when our server is unreachable.
  - If Actions limits (time, disk) make a full build impossible, write down what fails and publish the packs that do
    fit.
- **Integrity:**
  - The manifest is signed with an Ed25519 key. The private key is a GitHub Actions secret, never in the repo; the
    public key is pinned in the app.
  - The app accepts a pack only when the manifest signature and the file's sha256 match, from either source.
  - The same signature also covers the manifest our server serves.
  - Document how to create the key and set the secret, and what to do if it leaks (rotation: the app accepts the
    current and the next public key).
- The new hosts (`github.com`, and the host its release downloads redirect to) are allowed only for pack downloads.
  `NoOtherHostsTest` is updated to say exactly that.

## Part 3: the offer sheet (step 3) and the first-scan offer

- **Where it appears:** search, the scanner, and the recipe ingredient picker. It shows the result of the lookup
  that failed, and continues it after the download if the user waits.
- **If the user leaves the screen:** the download goes on in the background (the existing WorkManager download),
  with the existing notification and banner.
- **Sizes:** taken from the last manifest the app has seen. If it has none, use approximate sizes shipped with the
  app, marked "about".
- **"Not now":**
  - It is remembered. The sheet comes back at most once every 14 days, and never more than 3 times in all.
  - After that, a small line under the error state, "Download databases to search without internet", opens the same
    sheet.
  - The Food databases screen stays as it is.
- Follow UX rules:
  - equal buttons and nothing preselected except "Wi-Fi only";
  - EN and RU;
  - 200 % font;
  - TalkBack labels;
  - no nagging.

## Part 4: direct Open Food Facts lookup (step 4)

- **Barcode:** the Open Food Facts product API (v2) for that code. **Search by name:**
  - the Open Food Facts search API;
  - search when the user submits or stops typing for 600 ms, never on each key, and respect their published rate
    limits;
  - one request at a time, with a cancelled request cancelled on the wire.
- **User-Agent:** the app name, version and platform, with a project URL placeholder in config. No personal data and
  no email.
- **Results:**
  - Mapped with the existing OFF mapping, with the source "Open Food Facts (direct)" on the food sheet.
  - The existing plausibility check ("These values look wrong") applies.
  - A used product goes into the cache like any other, so the next scan finds it on the phone.
- **Disclosure:**
  - The first direct lookup shows one non-blocking line: "Our server is unavailable, so this lookup went directly to
    Open Food Facts. They see your IP address and what you looked up."
  - In Privacy, add a switch "Look up Open Food Facts directly when our server is down", on by default and explained
    there.
  - The Privacy request log records direct lookups like server lookups.
  - Offline-only mode never makes a direct lookup.
- **Failures:** if Open Food Facts can't be reached either, show the final state: Add from label, Quick add, Try again.
- **Update the docs:**
  - the README;
  - UX-FOUNDATION (the constraints at the top, and 5.3 errors and offline);
  - the privacy policy draft and the Data safety answers, if S5-01 has created them; otherwise list the needed
    changes in the notes for S5-01.

## Tests and checks

- Unit tests for the order of lookups in every combination:
  - packs present or absent;
  - server OK, not found, unreachable;
  - offer accepted, declined or unavailable;
  - direct lookup on or off;
  - offline-only.
- Also tests for the "Not now" memory and the signature check, including a tampered manifest and a tampered file.
- **Emulator and phone:**
  - with the local server stopped and no packs, scan and search, and the sheet appears;
  - "Download" fetches from the release mirror, and after that the scan works offline;
  - "Not now" leads to a direct lookup with the notice;
  - in offline-only mode there is no network at all;
  - with the server running, nothing changes from today.
- EN and RU, and 200 % font.
