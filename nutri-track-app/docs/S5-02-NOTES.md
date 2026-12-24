# S5-02 notes: never a dead end

## Morning summary

**Update of 24 December, 07:15.** You answered the notes at 05:15. The full account is at the top of
`S5-03-NOTES.md`; for S5-02 it means:

- **Food ids are decided:** 10 000 000 000 + FDC id, one block of 1 000 000 000 ids per source (FDC is block 10;
  11 to 15 are reserved for the sources of S5-04). The server starts from an empty database, so there is no
  renumbering migration. New commit `54abff3` on #77.
- **The app moves foods with old ids to the new ids by itself** when a pack or a server answer brings them (#87).
  **Basic foods is installed on your phone now**, and the 17 diary entries show the same foods and totals.
- **The "free space" text** is used only when space is the reason; other failures say what failed (#87).
- **Every "Decided … Confirm or change" below is confirmed** (your decision 5), and so are open questions 1 to
  10; question 0 is answered by the three points above.

The combined summary of the night, with the state of every PR's CI, is at the top of `S5-03-NOTES.md`. This is
S5-02 on its own.

- **All four parts are written, tested and in pull requests:** #77 and #82 (server, into `master`), #78, #79, #80
  and #81 (app, stacked, into `mobile-app`). Nothing is merged.
- **What a user gets:** Basic foods work on a new install without any network. Packs are accepted only with our
  signature, from our server or from a GitHub release. When our server is down, search, the scanner and the
  ingredient picker offer the databases, and after "Not now" the lookup goes to Open Food Facts with one line that
  says so. Offline-only mode sends nothing anywhere.
- **Tests:** the app's CI steps locally 1036 tests, the server's `mvn clean verify` 433 + 138 tests, 0 failed and
  0 skipped in both, before the pause. For what was added after it (the food numbering below): Docker did not
  start until 04:41; then the server's `mvn clean verify` passed locally as well, 442 + 140 tests, 0 failed,
  0 skipped.
- **Checked by hand:** on the emulator in Russian and English, at 100 % and 200 % font, and late in the night on
  the phone. The lists are under "Checked by hand".
- **Found on the phone, and the most important thing to read here: food ids.** The basic pack did not install on
  your phone. The cause was not the phone: a food's id depended on the database it came from, and the app's three
  sources of foods (the pack inside the app, the server, the packs built on GitHub) each had their own numbers.
  Fixed on the server (#77) and in the pack inside the app (#78). What is left for you to decide is in "Found on
  the phone: one numbering for foods".
- **Not done:**
  - **A download from the real github.com:** there is no release until #77 is merged, the secret is set and the
    workflow has run. Checked against a stand-in on this computer, with packs signed with the real key.
  - **A real barcode scan** with the server unreachable: the camera needs you.
- **Needs you:** the signing secret, the merges into `master`, the first run of the workflow, the Data safety
  answer. Details under "What only you can do".

## Start

- 2026-12-23 12:55. Free space on C: **562.0 GB**.
- Base: `mobile-app` at `49af7ff`. Server work on top of #74 (`docs/server-runbook`, `32ebcbf`), because #66 changed
  the refresh code this work touches.
- Phone: not visible over USB at the start (`adb devices` empty). Checked again before every phone step; it
  showed up at 23:20, after all four parts were written.

## Pull requests

In merge order. The app PRs (2 to 5) are stacked: each one is based on the one before. The two server PRs (1 and 6)
go into `master`; 6 contains 1.

| # | What | Into | Link |
|---|------|------|------|
| 1 | Server: signed pack lists, the weekly GitHub workflow, the release script; since 24 December also the food numbering and the import fix | `master` (on top of #74) | https://github.com/balmasov/nutri-track-bot/pull/77 |
| 2 | App, part 1: the basic pack inside the app | `mobile-app` | https://github.com/balmasov/nutri-track-bot/pull/78 |
| 3 | App, part 2: signature check and the second download place | `mobile-app` (on #78) | https://github.com/balmasov/nutri-track-bot/pull/79 |
| 4 | App, part 3: the offer to download databases | `mobile-app` (on #79) | https://github.com/balmasov/nutri-track-bot/pull/80 |
| 5 | App, part 4: Open Food Facts asked by the phone when our server is not there | `mobile-app` (on #80) | https://github.com/balmasov/nutri-track-bot/pull/81 |
| 6 | Server: the privacy page says what parts 2 and 4 send to GitHub and Open Food Facts | `master` (on #77) | https://github.com/balmasov/nutri-track-bot/pull/82 |

## Decisions

**Confirmed by you on 24 December 2026 (decision 5), all of them.**

### Part 1: the basic pack inside the app

- **The pack is 2.2 MB, not "about 1.3 MB".** It holds the same 13 653 foods as before. The difference is the list
  of brand names that the basic pack carries so that search can tell a brand from a food: 46 183 names with the
  full USDA Branded data, a handful with the small test set that the 1.3 MB number came from. So the APK grows by
  2.2 MB. **Decided: bundle it as it is,** because the brand list is part of how search ranks results and a pack
  without it would behave differently from the one the server publishes. Confirm or change (the other way is a
  smaller pack without the brand list, built only for bundling).
- **Decided: the file inside the app is the one my local server built tonight** (version `2026-12-24.1`, from the
  USDA releases of 2018-04, 2024-10-31 and 2026-10-29, with the food numbering of #77; the first file, `2026-12-23.1`,
  had one database's own numbers and was replaced), because no server has published a pack yet. When the first
  real release exists, its basic pack will have a later version and the same content, so every phone will be offered
  one 2.2 MB "Update" that changes nothing. To avoid it, run `tools/update_bundled_pack.py` with the published
  manifest before the store release.
- **Decided: a basic pack the user deleted is not put back,** not at the next start and not by an app update,
  because deleting it in Food databases is a choice. "Download" on that screen brings it back. This needs one new
  table, `bundled_pack` (schema 14 → 15), which records the version this phone has dealt with. Confirm or change.
- **Decided: the bundled pack updates like a downloaded one:** Food databases shows "Update available" and the user
  taps "Update". I added no automatic update, because no pack updates by itself today and that would be new
  background network use. Confirm or change.
- **Decided: an app update replaces the basic pack on the phone only when its own is newer** (by build time), so a
  newer downloaded pack is never replaced by an older bundled one.
- The line "Searching our server. You can download the database…" under the search of a new install no longer shows
  on a new install, because that install now has a database. It still shows when no database is on the phone.
- **Found on the way: the Android build unpacks a `.gz` file that is put inside the app and drops the ending.** With
  the first version the APK held `generic.sqlite` (6.5 MB, unpacked) where the app looked for `generic.sqlite.gz`,
  so on a phone the pack would never have been installed, while every test on the computer passed. **Decided: the
  file inside the app is called `generic.pack`** (the same bytes as the published `.sqlite.gz`), a test fails if a
  `.gz` name comes back, and `tools/check_release.py` now opens every release APK and checks that the pack in it
  is the file its description names and that nothing else lies beside it.
- **APK size, measured:** release APK **10.56 MB before, 12.75 MB after** (10 564 540 → 12 754 546 bytes; the same
  unsigned build of `mobile-app` and of this branch, both from clean outputs). The debug APK is 32.8 MB.
- **Import time, measured on the emulator:** the pack is in the database 3.0 s after the app's process starts, while
  the first screen ("Start") is still open.

### Part 2: signing and the second download source

- **Decided: one Ed25519 key signs in both places, GitHub Actions and the server,** because the prompt wants the
  same signature on the manifest our server serves, and the server builds its own packs (its own versions and
  checksums), so it has to sign them itself. The other way would be that the server stops building packs and only
  hands out the ones built on GitHub: fewer places for the key, but then the server depends on GitHub. Confirm or
  change.
- **Decided: I created the two key pairs (current and next) on this computer,** in
  `IdeaProjects\myAPP\kept\signing\pack-signing-current.pem` and `pack-signing-next.pem`, as S5-01 did with the upload
  key, because the app must be built with the public keys and they have to exist for that. The private keys were
  never printed and are in no log. **You set the secret** (one command, in `docs/deploy/pack-signing.md`); I did not
  touch the repository's secrets. Confirm or change (to change: make new keys, replace the two public keys in
  `signing-keys.txt` and `PackSigningKeys.kt`).
- **Decided: the signature covers the exact bytes of a small JSON document, and the app reads the packs from those
  bytes,** not from the fields next to it, because then nothing depends on how two JSON libraries write the same
  values. The document has no address in it: the same signed manifest is valid on our server and in the release.
- **Decided: the public keys live in one file of the server
  (`nutri-track-bot/src/main/resources/packs/signing-keys.txt`), the app pins the same two, and a test of the app
  compares them,** like the pack schema. The server refuses to sign with a key that is not in that file, so a wrong
  key stops the refresh instead of producing packs no phone takes.
- **Decided: the old fields of the manifest stay** (`packs` with `path`), because the API contract only changes
  additively and the app that is on your phone today reads them.
- **Decided: release assets are named `<name>-<version>.sqlite.gz` and `manifest.signed.json`,** the rolling release
  is `packs-latest`, the dated ones `packs-YYYY-MM-DD`, deleted after 28 days with their tags. `packs-latest` also
  keeps the files of the manifest before, so a download that has started can finish.
- **Decided: the workflow puts the packs of the last run back before the refresh,** so a pack whose content did not
  change keeps its version and the phones download nothing. Without it every weekly run would publish three new
  versions (the database on GitHub is new every time).
- **Decided: in a pull request the full build runs only with the label `build-packs`,** because it downloads about
  15 GB from USDA and Open Food Facts, and the open server PRs contain each other, so every later PR would start it
  again. The script's own tests run on every such PR.
- **Decided: "unreachable" is a network error, a timeout or a 5xx,** as the prompt says. A 429 (too many requests) or
  a 401 (app key) is an answer of a server that is there: it shows the old "couldn't reach the server" line and
  offers nothing. Confirm or change.

The app's side of part 2:

- **Decided: an app with this change installs no pack from a list that is not signed, our server's included,**
  because "accept a pack only when the signature and the sha256 match, from either source" leaves no room for an
  unsigned source. **What this means for the order of things:** the server must run with #77 and with
  `APP_PACKS_SIGNING_KEY` set **before** an app with this change reaches a phone. Until then such an app shows
  "This download couldn't be confirmed as coming from NutriTrack" for every download and update; search, barcodes
  and the pack inside the app work as before. The app that is on your phone today reads the old fields and is not
  affected by either order. Confirm or change (the other way is to accept unsigned lists from our own server for a
  while, which I did not do: it would be the hole the signature closes).
- **Decided: GitHub is asked only for a download the user started,** never by "look for updates" or anything in
  the background, because every request there shows GitHub the phone's IP address. Confirm or change.
- **Decided: two GitHub file hosts are allowed for the redirect,** `release-assets.githubusercontent.com` (what
  GitHub used tonight) and `objects.githubusercontent.com` (what it used before), over HTTPS only, and only for a
  request the pack downloader marked. If GitHub moves its files to a third host, downloads from GitHub stop
  ("couldn't reach the server") until an app update adds it; downloads from our server are not affected.
  Confirm or change.
- **Decided: an older pack is never installed over a newer one,** whichever place offers it. A list that was
  signed once stays validly signed for ever, so without this rule a host that was taken over could bring an old
  pack back; with it, the worst it can do is keep a new pack from arriving. It also covers the ordinary case that
  GitHub's weekly build is behind our server's.
- **Decided: the downloaded part carries the start of the file's checksum in its name,** because our server and
  GitHub each build their own files and the same version can be two different files. A part from one is never
  continued with the other's.
- **Decided: a server that has built no pack yet (empty list, nothing to sign) still reads as "The server doesn't
  have this database yet",** not as a failed check, and the sizes the phone already knows stay.
- **Decided: a release build accepts for `PACK_MIRROR_URL` only a release folder on `github.com` over HTTPS, or an
  empty value** (no second place); a debug build takes any address. So a store build cannot be pointed at a
  stand-in by accident. `tools/pack_mirror.py` is that stand-in for tests on this computer.
- **In the tests there is one pack list signed with the real key** (`ServerSignedManifest.kt`): the `signed` part
  of what my local server answered tonight. It is public data, the same every phone will receive, and it proves
  that what the server signs (JDK) is what the app accepts (libsodium) with the keys built into the app. Its
  packs are tonight's local builds, so nobody can use it for anything: the files exist only here, and the rule
  above keeps an older list from replacing newer packs. Confirm or change (the other way: remove it and trust
  the two sides' own tests).
- **This pull request carries a copy of two server files** from #77, `signing-keys.txt` and the `signed` part of
  the API contract, so that the app's tests compare against them instead of being skipped. They are identical to
  #77's, so the later merge of `master` into `mobile-app` has nothing to resolve.

### Part 3: the offer to download databases

- **Decided: the sheet comes up by itself at most 3 times in all, counting every time, the one of the first scan
  included,** and not within 14 days of the last time. "Never more than 3 times in all" could also be read as
  "comes back 3 times" (4 in all); I took the smaller number. What the user tapped in the sheet does not matter
  for the count: a sheet that came up is a sheet that came up. Confirm or change.
- **Decided: in search the sheet comes up by itself only when the phone found nothing for the text,** and only
  after the typing has rested for 700 ms. When the phone found something (everyday foods are on every phone now),
  the list shows with the line "Download databases to search without internet" above it. A sheet that jumps over a
  list the user is about to tap is the kind of interruption "no nagging" rules out, and with results on the screen
  the user is not at a dead end. In the scanner there is never a result under it, so there it always comes up
  (within the 14 days / 3 times rule). Confirm or change.
- **Decided: the line is shown under every lookup that failed because the server is not there, from the first time
  on,** not only after the three sheets are used up. Otherwise a user who closed the sheet by accident would have no
  way back to it for 14 days.
- **Decided: the first-scan offer waits until the scanned product is dealt with.** The sheet appears when the amount
  sheet (or the label form) is closed, not over it. If the first scan finds nothing, it appears at once.
  "The first scan" is the first barcode lookup, scanned or typed, after this version is installed, while neither
  database with barcodes is on the phone.
- **Decided: which databases count for which lookup.** A barcode: Packaged products and More barcodes. A search by
  name: Basic foods and Packaged products (search by name does not look into the Open Food Facts table). The sheet
  lists the databases of that lookup that are not on the phone.
- **Decided: a database the last pack list did not have is not offered,** because the download would end in "The
  server doesn't have this database yet". A phone that has never seen a list is offered all of them, with the
  sizes that came with the app ("about 2.2 MB", "about 61 MB", "about 34 MB": the first build on GitHub).
- **Decided: "the download can't start" means: 6 seconds after "Download" nothing runs** (it waits for Wi-Fi or for
  any network), or it failed. The sheet then stays open and says which; the download stays queued. Part 4 hooks
  the direct lookup onto this.
- **Decided: "Not now" and "Download" are the same tonal button twice.** "Download" is greyed until a database is
  ticked, because nothing is ticked beforehand. At 150 % font and more the two go under each other.
- **Decided: the memory is a table of its own (`pack_offer`, schema 16) and is not in the backup,** like everything
  else about packs: a restored phone has no packs, so it starts its offers afresh.
- **Found on the way, not changed:** Packaged products are found by name only while Basic foods is on the phone,
  because the list of brand names is part of the basic pack. A phone whose basic pack was deleted and that
  downloads only Packaged products finds them by barcode, not by name. On a normal phone the basic pack is always
  there (it comes with the app). To change it, the server would have to put the brand list into the Packaged
  products pack as well. Say if you want that.

### Part 4: Open Food Facts asked by the phone

- **Decided: the direct lookup is taken whenever our server is not there and no sheet stands in the way,** not only
  in the moment after "Not now". That is: after "Not now"; when the download cannot start; when the sheet does not
  come up because it was up lately (the 14 days / 3 times of part 3); and when the databases are on the phone and do
  not have the product. Because the stage is called "never a dead end": a user who said "Not now" last week would
  otherwise stand at "couldn't reach the server" today. The strict reading of the prompt is "only right after 'Not
  now' or a download that can't start". Confirm or change.
- **Decided: after "Download" the same lookup runs again, and only if it ends the same way does it go on to Open
  Food Facts.** If the user closes the sheet while the download runs, nothing more happens for that lookup: the card
  with the line stays, the download goes on.
- **Decided: in search Open Food Facts is also asked when the phone found something,** and its products are listed
  below the phone's in a group of their own, "Open Food Facts (direct)". A brand name finds little on a phone
  without the big databases, and no sheet comes up there (part 3), so without this the user would see two USDA rows
  and nothing else. Confirm or change (the other way: only when the phone found nothing).
- **Decided: the app keeps to about half of what Open Food Facts allows:** 8 product reads and 5 searches a minute
  (they allow one address 15 and 10), one request at a time, and one minute of silence after they answer 429 or
  503. A lookup over the budget is not sent, and the screen says "Too many lookups in a minute for Open Food Facts.
  Try again in a minute." Because a ban hits the user's whole address, every other app that uses Open Food Facts
  there included, and the user could do nothing about it. Confirm or change the numbers.
- **Decided: the search uses their older address `/cgi/search.pl`,** because their v2 API has no search by text
  (their documentation says so; I checked the answer shapes with three requests tonight). It is slow: 2 to 8
  seconds tonight. The screen says "Searching Open Food Facts" meanwhile.
- **Decided: a search goes out when the typing has rested for 700 ms, or at once with the keyboard's Search key.**
  The prompt says 600 ms; 700 is the pause part 3 already uses before the sheet, and one pause for both keeps the
  screen from changing twice. Never on each key; a search that is replaced is cancelled on the wire.
- **Decided: the User-Agent is `NutriTrack/<version> (Android; +<project page>)`, and the page is empty until you
  set it** (`PROJECT_URL`, a setting of the build), so today it is `NutriTrack/0.1 (Android)`. Open Food Facts asks
  apps for `AppName/Version (ContactEmail)`; the prompt rules out an email, so it is a page. A release build refuses
  a value with `@` in it.
- **Decided: the product is mapped with the rules of our server** (`OffJson` follows the server's `OffProductParser`
  field by field, with the same test cases). A product without energy, or with values no food can have, is not
  used, as on the server; then the lookup ends in "Not found". "These values look wrong" applies as to any Open Food
  Facts product.
- **Decided: "Open Food Facts (direct)" is kept in a table of its own, `off_direct` (schema 16 → 17),** next to the
  ordinary product row. I could not add a new kind of origin to the product table itself: its definition has to
  equal the server's pack schema, and a test compares them. When our server or a database later brings the same
  barcode, the product is an ordinary "Open Food Facts" one again. The mark is not in the backup.
- **Decided: a product from a direct search is stored only when the user opens it,** like a food of our server.
  A list of results is not stored. A barcode's product is stored at once, so the next scan finds it on the phone.
- **Decided: the line about the first direct lookup is shown once per install, with that lookup.** In the scanner
  it is a card, and it is also inside the product's sheet: on the emulator the sheet opened over the card and the
  line could not be seen until the sheet was closed. It goes with the next product. In search it stands above the
  results until the screen is left. That it was shown is in the backup, so a restored phone does not show it again.
  Confirm or change.
- **Decided: the Privacy switch is in the backup, and a backup from before it restores it as on** (its default).
  In offline-only mode it is shown off and disabled, with "Off while the app works offline only"; what the user
  chose is kept for when they go online again.
- **Decided: the final state in search has no "Add from label" button of its own.** Search has no barcode, and the
  label form belongs to one. It offers "Scan a barcode" (which leads to the label form), "Quick add" and "Try
  again". In the scanner it is "Add from label", "Quick add", "Try again", as the prompt says. In a recipe's
  ingredient picker there is no "Quick add": an ingredient has to be a food. Confirm or change.
- **Decided: "Not found" from Open Food Facts is the ordinary "Not found",** with "Add from label". Our server is
  not told, and the barcode is not remembered as unknown, because the server may know it when it is back.
- **Decided: a release build accepts for `OFF_DIRECT_URL` only `https://world.openfoodfacts.org` or nothing** (then
  the app never asks Open Food Facts and has no switch); a debug build takes any address.
- **Decided: I added one line to the store listing draft** (EN and RU): "If our server is down, the lookup goes to
  Open Food Facts instead, and the app tells you. You can turn that off." Because the line above it says the app
  sends a food name "to our server. Nothing else". Confirm or change.
- **Your call: the Data safety form.** A direct lookup sends what the user looks up, with the phone's IP address,
  to a third party. I changed the suggested answer for "In-app search history" to **Shared: yes**
  (`docs/release/play-console-forms.md` says why, and what would make "no" honest: build without `OFF_DIRECT_URL`,
  or ask before the first direct lookup instead of telling at it).
- **The privacy policy drafts** in `docs/release` have a new section, "When our server can't be reached" (GitHub
  and Open Food Facts), in both languages. The text the server shows at `/privacy` gets the same section, line for
  line, in #82. Merge #82 before an app with part 4 is released, so that the policy is true when the app does it.
- **Found on the way: the CI of #80 failed once in SQLDelight's migration check,** with "Comparison method violates
  its general contract" inside the library that reads the database schema (`schemacrawler`, on a pool thread). Our
  code is not in that stack, the same check passed here every time, and the re-run passed. **Decided: re-run, no
  change to the build,** because the library's single-thread switch (`SC_SINGLE_THREADED`) does not reach the
  separate process the check runs in (tried), and the only other fix is a retry in `app-ci.yml`. If it comes back
  often, say so and I add the retry.
- **Found on the way, not changed:** at 200 % font the title of the Privacy screen in Russian breaks inside the
  word («Конфиденциальнос-ть»). It did before this stage.

## Found on the phone: one numbering for foods

**Decided on 24 December:** the rule is confirmed as written here; no migration on the server (it starts empty);
the app adopts the new ids by itself (#87); the "free space" text is fixed (#87). What follows is the night's text.

**What happened.** After the update your phone showed, in Food databases: "Basic foods … Couldn't save the database.
Check the free space on this phone." The phone has 4.6 GB free. The real cause: it holds 12 foods it once got from
your development server, with that server's numbers. Food 5677, for example, is a USDA Branded product there; in the
pack 5677 was an SR Legacy food. The app refuses a pack whose numbers mean other foods than the ones it has, and
it is right to: diary entries and recipes point at foods by number.

**Why this was not only about your phone.** A food's id was the row counter of the server's database
(`BIGSERIAL`). So it depended on when and in what order a database was filled. This stage made three sources of
foods for one phone: the pack inside the app (built from a database on this computer), the server's answers (its
own database), and the weekly packs from GitHub (a new empty database every Sunday). No two of them agreed. A phone
with the pack from inside the app would have refused the first pack from GitHub and the first answer of a real
server. And one week's GitHub packs would have stopped fitting the week before as soon as USDA added a food.

- **Decided: a USDA food's id is 10 000 000 000 + its FDC id, in every database** (`FoodIdRange.FDC_ID_BASE`, server
  PR #77), because the FDC id is USDA's own number for the food: it is the same everywhere and unique across
  Foundation, SR Legacy, FNDDS and Branded. The base keeps these ids away from the numbers a database's counter
  gives (446 509 at most today; the bot's users' own products still get those) and below 1 000 000 000 000, where
  the app numbers the user's own products. The highest FDC id today is about 2.8 million. **Confirm or change
  before the first release: once a pack is on a phone, the base cannot change.**
- **Decided: a food that is already in a database keeps the id it has,** because diaries of the bot's users point
  at it. So **a database filled before 24 December keeps its own numbers**, your development database included,
  and its answers and packs do not fit the packs from GitHub. A database that starts empty gets the common numbers
  by itself. **Decided: no renumbering migration tonight,** because it would rewrite every table that points at a
  food, in a database whose content I do not know. Confirm or change (say if you want that migration; with no
  production server yet, starting the VPS from an empty database needs none).
- **Decided: the pack inside the app was rebuilt with the common numbers** (version `2026-12-24.1`: the same 13 653
  foods with the same values; PR #78, merged forward through the stack with merge commits). When the first real
  release exists, `tools/update_bundled_pack.py` replaces it as before.
- **Decided: the app does not renumber foods it already has.** That is what your phone would need: its 12 foods
  with old numbers keep Basic foods from installing, with either pack. The app could "adopt" the new id when the
  same food (same source and FDC id) is on the phone under another one, and re-point diary entries, recipes and
  templates. I did not build it: it rewrites references in a real diary, and no released phone can have old
  numbers. **Your phone stays without Basic foods until you decide:** ask for that step, or accept it for this one
  test phone. Confirm or change.
- **Decided: the text stays "Couldn't save the database. Check the free space on this phone."** for this case too.
  It is wrong here, and it pointed the search for the cause the wrong way at first. Stage 2 put "no space" and "does not fit the foods here" under one
  failure (`PackFailure.STORAGE`). A separate failure with its own sentence and without "Try again" is a small
  change; I left it because it adds a text to translate and check, and with one numbering a released phone cannot
  get there. Confirm or change.

**The pack build on GitHub that never finished.** The run "Build the packs" of #77 (label `build-packs`) logged
"BRANDED: staged 443279 foods" and then nothing for five hours, until it was cancelled. The same import takes 90
seconds on this computer. In an empty database the planner has no statistics for the 430 000 Branded foods the
import has just written and expects one row; for the joins that follow it then picks a plan that reads the whole
staging table once per food. On this computer autovacuum analyzed the staging table in time, and with those
statistics the planner picks the right plan (both plans shown with `EXPLAIN` on a copy). The plan of the run on
GitHub itself is not on record, so the cause is concluded, not seen.

- **Decided: the import runs `ANALYZE` on its staging tables and on `food` inside the merge** (#77, the same
  commit), so the plan no longer depends on autovacuum's timing. Confirm or change.

**Checked.**

- The changed import, all four USDA files into an empty database: 82 seconds; 446 509 foods, every id = base + FDC
  id; compared with the database the unchanged code filled: the same foods with the same names, calories and
  states (0 differ), and the same row counts in the six tables that hang on them.
- A food put in by hand with an old number (4242) kept it through an import, and got its name, portion and
  nutrient sources from the import.
- Server tests: `mvn clean verify` locally on `5d87a0d` (at 04:42, once Docker worked again): 442 unit and 140
  integration tests, 0 failed, 0 skipped, with two new integration tests for the id rule. The same in #77's CI.
  One existing test compared a food id as a 32-bit number and failed on the first push; it is fixed. I searched
  the server, its Mini App and the app for other places that take a food id for a 32-bit number and found none;
  the bot's buttons stay within Telegram's 64 bytes.
- Emulator, a clean install of the build with the new pack: 13 653 foods, all with the common numbers. Then,
  against a local server on the database with the common numbers: a search for "sun-maid raisins" showed the
  server's products ("Онлайн"); one was logged (stored under the server's id); "Packaged products" (51 MB) was
  downloaded from that server and installed beside it: 446 509 foods, `integrity_check` and `foreign_key_check`
  clean, the entry still points at its food. This is the step that failed on the phone.
- Emulator that still had last night's pack with one database's numbers: the new pack is refused with the "free
  space" text and the old pack stays, as designed. Only tonight's unmerged builds ever had that pack.
- App tests with the new pack: `BundledPackFileTest` and the pack and contract tests pass; the full local run and
  the CI of all eight app PRs ran with it.
- **The run "Build the packs" on GitHub with both changes passed in 16 minutes** (the refresh step 14 minutes; before
  it did not finish in five hours). It built all three packs from an empty database: 13 653 basic foods, 432 856
  packaged products, 537 517 Open Food Facts products. I downloaded them and compared: **every one of the 13 653
  basic foods has the same id as in the pack inside the app, and every one of the 432 856 packaged products the
  same id as in the pack built on this computer.** That run signs nothing (a pull request has no key) and publishes
  nothing.

## Checked by hand

Emulator: Pixel 7, API 35. The phone (Pixel 10, Android 17) became visible at 23:20; what was checked on it is at the
end of this section.

**Part 1 (#78).** New install in English: "rice" and "chicken breast" find foods with the network off; Food
databases shows "Basic foods · 13,653 foods · 2.2 MB · On this phone". Deleting the pack and restarting the app
leaves it deleted and offers "Download". New install in Russian at 200 % font: «гречка» finds buckwheat, the
Food databases screen reads without cut text. Update over the app of `mobile-app` with one diary entry: the entry
is kept and the pack arrives.

**Part 2.** A debug build with `PACK_MIRROR_URL` set to `tools/pack_mirror.py` on this computer, which answers like
a GitHub release (a redirect to another address, then the file), with the packs my local server signed with the
real key:

- Local server stopped, "Download" on Packaged products: the list and the 61 MB file came from the stand-in, the
  pack was installed (432,856 products). The stand-in's log shows only `User-Agent: NutriTrack/0.1`, no app key.
- Privacy → Requests shows it: "List of food databases · no answer", "List of food databases, from GitHub ·
  answered", "Food database download from GitHub: branded-2026-12-23.1.sqlite.gz · answered".
- A list that was changed after signing (one size, by one byte): "This download couldn't be confirmed as coming
  from NutriTrack, so it wasn't used. Try again later." No file was asked for.
- A pack file with one changed bit: "The downloaded file was damaged. Try again." Nothing was installed.
- Local server running again, "Try again": the pack came from our server, the stand-in was not asked at all.
- Offline-only mode: the rows offer no download, and the stand-in saw no request.
- Russian at 200 % font: the failure text, the Privacy paragraph about GitHub and the request log read in full.

**Part 3.** Same build and stand-in, local server stopped unless said otherwise.

- No pack on the phone, search "oreo": after a moment the sheet "Our server can't be reached" with Basic foods
  (2.2 MB) and Packaged products (61 MB), nothing ticked, "Wi-Fi only" on. "Not now": the sheet stays away; the
  line "Download databases to search without internet" is above "Nothing found".
- The line opens the sheet again. Packaged products ticked, "Download": progress in the sheet ("Downloading · 31 %",
  "Installing · 51 %"), fetched from the stand-in; the sheet closed by itself. Then Basic foods the same way: the
  sheet closed and the list filled with Oreo products by itself, still without the server.
- Scanner, server running, no barcode pack, first barcode typed: the product opened from the server; when its
  amount sheet was closed, "Scan without internet?" came up. "Not now".
- Server stopped, another barcode: "Couldn't reach the server" with "Add from label", "Scan again" and the line;
  no sheet (it had just been up).
- With the memory emptied, in Russian at 200 % font: the same barcode brought up «Наш сервер недоступен» with the
  barcode in the text; all of it readable, the two buttons under each other. «Скачать»: progress, the sheet
  closed, the same barcode was looked up again and its product opened, with no server.
- Offline-only mode: "The app works offline only", no line, no sheet, no request to the stand-in, nothing counted.
- An update over the app of part 2 kept the diary entry (schema 15 → 16).
- For TalkBack, by the accessibility tree: each database is one item that can be ticked, holding its name, what it
  adds and its size; "Wi-Fi only" is one item that can be switched. Not listened to with TalkBack itself.

Not checked by hand in part 3: the ingredient picker of a recipe. It is the same screen code as the diary's search;
checked with part 4, below.

**Part 4.** Same build and stand-in. The direct lookups went to the real `world.openfoodfacts.org` from the
emulator, about a dozen requests in all. Barcodes were typed ("123"), not scanned.

- Local server stopped, no barcode database, barcode of a jar of Nutella: the sheet "Our server can't be reached";
  "Not now"; the product opened with the source "Open Food Facts (direct)" and the line "Our server is unavailable,
  so this lookup went directly to Open Food Facts. They see your IP address and what you looked up." Logged.
- The same barcode again: found at once, from the phone, without the line. Privacy → Requests lists one "Barcode,
  to Open Food Facts: 3017620422003 · answered" for both lookups.
- Search "kinder": the phone's one food, then the group "Open Food Facts (direct)" with ten products. The log has
  one "Search, to Open Food Facts: kinder", not one per letter. A product opened from the group has the source
  "Open Food Facts (direct)", and only that product was stored on the phone.
- More shows "Food search: the NutriTrack server only / If it is down: food search asks Open Food Facts". Privacy
  has the paragraph and the switch with its explanation.
- Switch off: another barcode ended in "Couldn't reach the server" with the line; the log has "Barcode: … · no
  answer" and nothing to Open Food Facts. The More row is one line again.
- Offline-only mode, switch on: the barcode gives "The app works offline only", the search shows the phone's foods
  only, Privacy says "Off while the app works offline only", and the log says "No requests since the app started".
- Airplane mode (no network at all), online mode: the sheet, "Not now", then "We couldn't reach our server or Open
  Food Facts." with "Add from label", "Quick add", "Try again" and the line. "Quick add" opens its sheet in the
  scanner. "Try again" without network: the same card, no second sheet. Network back, "Try again": the product
  opened from Open Food Facts.
- Local server running, the same card, "Try again": the server answered, the product's source is plain "Open Food
  Facts", and nothing was sent to Open Food Facts by the phone.
- "Download" from the line, server stopped: the database came from the stand-in, the sheet closed by itself, the
  same barcode was looked up again; it was not in the database, so the lookup went on to Open Food Facts and the
  product opened.
- A recipe's ingredient picker, server stopped: search shows "Offline — showing foods on this phone", the line, the
  phone's foods and the group "Open Food Facts (direct)"; a product from it opens with the note that adding it
  copies it to My products. Its scanner without network ends in "We couldn't reach our server or Open Food Facts.
  You can add this product from its label, or try again." with "Add from label" and "Try again", no "Quick add".
- Asking too often (several searches within a minute, by accident): "Too many lookups in a minute for Open Food
  Facts. Try again in a minute." with "Try again"; a minute later the search worked.
- Russian at 100 % and 200 % font, English at 200 %: the product sheet with the line, the final state, the search
  group and the Privacy switch read in full. At 200 % in Russian the final state's buttons need a scroll; they are
  reachable.
- The update over the app of part 3 kept the diary (schema 16 → 17).

Not checked: a download from the real `github.com`. No release exists until #77 is merged and the workflow has
run once; until then the address answers 404 and the app says "couldn't reach the server".

**On the phone** (the build of the last branch of the night, installed over your `0.1-rehearsal` with
`adb install -r`, after an in-app backup made with the old build):

- The update kept the diary: every entry as before (compared row by row), schema 14 → 21.
- Basic foods did **not** install: see "Found on the phone: one numbering for foods". So search on the phone found
  only the foods it already had.
- English at 200 % font, server unreachable: a search for "banana" brought the sheet ("Our server can't be reached
  … “banana” isn't on this phone…", Basic foods 2.2 MB, Packaged products 61 MB, "Wi-Fi only", "Not now",
  "Download"); after "Not now" the search said "Offline — showing foods on this phone", showed the line "Our server
  is unavailable, so this lookup went directly to Open Food Facts. They see your IP address and what you looked
  up." and the group "OPEN FOOD FACTS (DIRECT)". **That one lookup ("banana") really went from your phone to Open
  Food Facts.** All of it read in full.
- Not done on the phone: a download of a pack (none fits it, see above), the Privacy switch, offline-only mode, a
  real scan with the camera. They were checked on the emulator, with typed barcodes.

## The server build inside the app stack

`mvn verify` run **inside an app branch of this stack** (#79 and everything after it) fails in one test:
`AppApiIT.openApiContractAgreesWithTheResponses` says the manifest has `generatedAt` and `packs` where the contract
has `generatedAt`, `packs` and `signed`. Nothing is broken: the app branches carry the contract with the `signed`
part (the app's own `ApiContractTest` reads it), while the server code in them is still `mobile-app`'s, which does not
sign. The server code that does is in #77, which goes into `master`.

- So the server was verified where its code is: on the branch of #82 (which contains #77), with the app stack's
  schema files given to `PackSchemaTest` (`-Dnutritrack.app.sqldelight.dir=<app branch>/shared/src/commonMain/sqldelight/com/nutritrack/shared/db`).
  That run is green for every app branch of the night: 433 unit and 138 integration tests, 0 failed, 0 skipped.
- GitHub does not run the server workflow for pull requests into `mobile-app`, so no PR check is red because of this.
- It goes away by itself in the merge order of the summary: #74, #77 and #82 into `master`, then `master` into
  `mobile-app` (the usual catch-up merge), then the app PRs. If the app PRs are merged first, `mobile-app` has that
  one red server test until `master` is merged into it.

## Open questions

**State on 24 December:** question 0 is answered (see the top). Questions 1 to 10 are confirmed as decided.

Most important first. Each one is a "Decided" above; this is the order in which to look at them.

0. **The food numbering** ("Found on the phone: one numbering for foods"): the base 10 000 000 000 + FDC id, to
   confirm before the first release; what to do with databases that have old numbers; whether the app should adopt
   new numbers for foods it already has (your phone); the "free space" text.
1. **The order of release** (part 2). An app with this stage installs packs only from a signed list. So the server
   needs #77 and `APP_PACKS_SIGNING_KEY` before such an app reaches a phone. Is that order fine, or should the app
   accept unsigned lists from our own server for a while?
2. **Data safety form** (part 4). A direct lookup sends what was looked up to Open Food Facts, so I changed the
   suggested answer for "In-app search history" to "shared". Confirm, or choose one of the two ways that make "not
   shared" honest.
3. **When the phone asks Open Food Facts** (part 4). I took "whenever our server is down and no sheet stands in the
   way". The strict reading is "only right after 'Not now' or a download that can't start".
4. **Open Food Facts in search when the phone found something** (part 4): listed below the phone's results. Or only
   when the phone found nothing?
5. **One signing key in two places** (part 2): GitHub Actions and the server. Or should the server stop building
   packs and hand out GitHub's?
6. **How often the sheet comes up** (part 3): 3 times in all, the first-scan one included. Or 3 times after it?
7. **The basic pack is 2.2 MB, not 1.3 MB** (part 1), because of the brand list. Keep, or build a smaller one for
   bundling?
8. **The budget for direct lookups** (part 4): 8 product reads and 5 searches a minute, half of what Open Food Facts
   allows.
9. **One line in the store listing** about the direct lookup (part 4).
10. **Packaged products by name need Basic foods on the phone** (part 3, found on the way). Should the server put the
    brand list into the Packaged products pack too?

## What only you can do

- **The signing key.** Set the repository secret `PACK_SIGNING_KEY` and the server's `APP_PACKS_SIGNING_KEY` (one
  command each, in `docs/deploy/pack-signing.md`). The two key files are in `IdeaProjects\myAPP\kept\signing\` and
  nowhere else: **back them up**. I did not touch the repository's secrets or settings.
- **Merge the server PRs** into `master`, in this order: #74, #77, #82.
- **The first real release.** After #77 is merged and the secret is set: Actions → "Packs" → "Run workflow". It
  takes a few hours (about 15 GB of downloads). Then the release `packs-latest` exists.
- **After that release:**
  - check one download from the real `github.com` on the phone with our server stopped (tonight it was checked
    against a stand-in on this computer);
  - run `tools/update_bundled_pack.py` with the published manifest before the store release, so that phones are not
    offered an update that changes nothing.
- **For the release build:** `PACK_MIRROR_URL` (the release folder on github.com) and `PROJECT_URL` (the project's
  page, for the User-Agent). Tell Open Food Facts about the app; they ask apps to.
- **The Data safety form** in the Play Console (question 2 above).
- **On the phone:** what was checked is under "Checked by hand". Still to do there: a download of a pack once the
  phone can take one, the Privacy switch, offline-only mode.
- **The camera.** On the emulator every barcode was typed. A real scan with the server unreachable is still to do.
