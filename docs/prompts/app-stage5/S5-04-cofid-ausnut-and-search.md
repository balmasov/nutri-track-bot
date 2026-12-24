# S5-04: UK CoFID (server + offline), AUSNUT 2023 (server only), and search that finds dishes

Research behind this prompt: `docs/data/food-db-licences.md` (read §2, §4, §6 and §7 in full). Base: `master` for the
server, `mobile-app` for the app (after S5-03 if merged, otherwise on top of its last PR). One PR per part; server
PRs into `master`, app PRs into `mobile-app`, stacked. Don't merge. Work without asking me. Decisions go into
`nutri-track-app/docs/S5-04-NOTES.md` as "Decided: X, because Y. Confirm or change.", with a morning summary on top.
The phone, disk and clean-up rules of S5-01 apply.

## The owner's decisions

- **UK CoFID 2021:**
  - copied to our server and searchable there;
  - **also searchable offline**, through a downloadable pack, and through the S5-02 fallback when the server can't be
    reached.
  - Only the GOV.UK xlsx. **Never** the Quadram/FN-NBRI API, labelling dataset or gap-filled values, which are CC
    BY-NC-SA.
- **AUSNUT 2023:**
  - copied to our server and searchable **only through the server**: no pack and no offline copy;
  - results from it come only when the server answers.
  - Its licence is not settled (the report, §4). Put it behind an env flag (`AUSNUT_ENABLED`, default `false` in
    `.env.example`) so it can be switched off without a release, and write the open licence question in the notes.
- **The principle stays:** everything is copied to our server, and the phone asks our server first; external
  resources are only the last resort (S5-02).

## Part 1: server import of CoFID and AUSNUT (PR into `master`)

- **Importer:** `--import-cofid` and `--import-ausnut`, part of the weekly refresh (`--refresh-data`).
  - Download from the official URLs in the report, and keep the files in the import cache.
  - Re-import only when the file's checksum changes. CoFID rarely changes, so most weeks this is a no-op that logs
    one line.
- **Stable food ids (owner decision after S5-02).** A food's id must not depend on the database or the import order.
  USDA is already `10 000 000 000 + FDC id` (`FoodIdRange.FDC_ID_BASE`). Each new source gets its own block of
  1 000 000 000 ids above that, derived only from the source's own food code:
  - CoFID: `11 000 000 000 + code`, where the code "11-001" becomes 11001;
  - AUSNUT: `12 000 000 000 + numeric part of the survey ID`;
  - `13…` Taiwan TFDA, `14…` Japan MEXT (reserved for later);
  - `15…` computed recipes (Part 4: their number in the curated file).
  Put the blocks in `FoodIdRange` with a test that no two sources can overlap, and that every id stays below the
  app's `USER_ID_BASE` (1 000 000 000 000). If a source's code can't be mapped to a number one-to-one, stop and
  write the case in the notes; don't use a hash.
- **Schema:** a Flyway migration. Each row keeps:
  - `source` (`cofid`, `ausnut`) and the source's food code;
  - the source's own name, plus an English display name (CoFID is English; AUSNUT is English);
  - the food group;
  - `carb_definition` (`by_difference` | `available_mono_eq` | `available_weight`) and `energy_basis`.
  Keep each source's licence and attribution in one table that the API and the packs read from.
- **Mapping, as in the report §6:**
  - **CoFID carbohydrate:** store the available carbohydrate as given, plus the conversion to actual weight (÷ 1.05;
    for a row known to be mainly starch, ÷ 1.10, as the user guide says).
  - **Fibre:** store AOAC fibre where present, and NSP separately, marked as NSP. Never add NSP to carbohydrate
    silently.
  - **Energy:** keep the source's own kcal. Don't recompute it.
  - **AUSNUT:** kJ to kcal with ÷ 4.184 where only kJ is given, and fibre as given.
  - "Tr" becomes 0 with a trace flag. "N" and blanks become NULL, never 0.
  - CoFID "weighed with …" rows are converted to the edible portion with EDPOR, or skipped (note which).
- **How carbohydrate is shown, so day totals are comparable:**
  - The API returns carbohydrate in the USDA style (by difference) when it can be derived: available by weight +
    AOAC fibre.
  - When AOAC fibre is missing, it returns the available carbohydrate with a flag. The app then shows "carbs
    (available)" for that food, and the day total is marked incomplete in the existing way.
  - Document this in `docs/data/` next to `fdc-mapping.md`, as `cofid-ausnut-mapping.md`.
- **Attribution:**
  - CoFID: "Contains public sector information licensed under the Open Government Licence v3.0", with the link to
    the licence.
  - AUSNUT: "© Food Standards Australia New Zealand", with no suggestion of endorsement.
  - Both go in the API's food detail, in About's licence list and on the food sheet's source line ("UK CoFID",
    "AUSNUT 2023").
- **The API:** search and food detail include the new sources, with a `source` field. The packs manifest gets a
  `cofid` pack, signed like the others (S5-02). AUSNUT never goes into any pack: add a test that fails if it does.
- Tests: importer unit tests on small fixture files (real rows from the files, trimmed), an IT for import → search →
  detail → pack, and the flag on and off.

## Part 2: search that finds dishes (server, and the same rules on the phone)

Make "chicken curry", "chicken carry", "fried rice", "tikka masala", "burrito" and "shawarma" find the right foods.
Write these and about 40 more real queries as a test set with the expected top results, a mix of US, Indian,
Mexican, Asian and Russian dishes, and use it to measure before and after. Report the numbers in the notes.

- **Word order:** "fried rice" finds "Rice, fried …"; "chicken curry" finds "Curry, chicken …". Match tokens, not
  the whole string.
- **Typos:** the existing trigram fallback, tuned so that "chicken carry" puts chicken curry first, without
  flooding unrelated results.
- **Synonyms and spellings:** a small data file of aliases, not code constants:
  - shawarma → doner kebab / gyro;
  - tikka masala ↔ tikka;
  - pelmeni → dumplings, meat;
  - qeso/queso;
  - dal/dhal;
  - kabob/kebab;
  - and others the test set needs.
  Each alias is reviewed for being a fair "closest match", and the result shows its real name, never the alias.
- **Ranking:**
  - a food whose name starts with the query's main word ranks above one that only contains it;
  - generic foods rank above branded ones unless a brand word is typed (existing rule);
  - for dishes, one result per dish name across sources, de-duplicated by normalized name, with the others under "Other sources (2)" on the food sheet;
  - prefer the US source (FNDDS) when it has the same dish; then CoFID; then AUSNUT.
- **Russian queries:**
  - the RU UI searches English names through the existing translation or alias approach, if there is one; check what
    the app does today;
  - otherwise add a reviewed RU→EN alias file for the 300 most common foods and dishes (борщ, плов, пельмени, гречка,
    сырники, шаурма …).
  - Note it as a decision.
- **The same matching on the phone** (offline search over the packs: basic USDA, Branded, OFF and the new CoFID
  pack), so offline results follow the same rules. Share the alias file: ship it with the app and update it with the
  packs.

## Part 3: the app (PR into `mobile-app`)

- **The CoFID pack:**
  - in More → Food databases, and in S5-02's in-place offer sheet;
  - with its size and "UK dishes: curries, biryani, samosas, kebabs …";
  - its attribution in About.
- **Food sheet:**
  - the source line shows "UK CoFID" or "AUSNUT 2023";
  - "carbs (available)" where it applies, with a one-line explanation on tap;
  - "Other sources (2)" opens the alternatives.
- **AUSNUT results:** they appear only from the server and are cached on use like any server result (one food the
  user logged). This is not bulk copying; note it.
- EN and RU, 200 % font, TalkBack labels.

## Part 4: computed dishes for what no database has (only after parts 1–3)

For dishes still missing after CoFID and AUSNUT, for example shawarma, pelmeni, butter chicken and pad see ew:

- **A curated recipe file in the repo:** dish name (EN, RU), ingredients with grams from **published recipes**
  (cite each source; ingredient lists and amounts only, no recipe text), and the yield (cooked weight factor) from
  USDA retention/yield data where it exists.
- **The server computes nutrients per 100 g** from USDA (public domain) and CoFID (OGL) ingredients with the same
  math as `RecipeMath`. These are no hard-coded nutrition numbers: every value comes from the source ingredients.
- **They appear as source "Computed recipe"**, with the ingredient list visible on the food sheet, and the user can
  copy it into their own recipe to adjust it.
- Start with about 30 dishes picked from the test set's misses, and list them in the notes.

## Checks

- Server: `mvn verify`, with the import ITs and the search test set (with the before and after numbers).
- App: full CI. On the phone and the emulator:
  - search the test set's 10 hardest queries online;
  - then stop the server: CoFID and the basic foods still answer offline, and AUSNUT doesn't;
  - then turn on offline-only.
- Clean up Docker, the emulators and build outputs at the end, and write the free disk space.
