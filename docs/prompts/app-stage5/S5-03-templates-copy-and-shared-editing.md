# S5-03: Day templates, copying between coach and students, editing a student's diary, fast editing of a day

Base: `mobile-app` (after S5-02 if it is merged, otherwise on top of its last PR). One PR per part, stacked, into
`mobile-app`; don't merge. Work without asking me. Decisions go into `nutri-track-app/docs/S5-03-NOTES.md` as
"Decided: X, because Y. Confirm or change.", with a morning summary on top: PR links, CI state, hand tests, open
questions. The phone, disk and clean-up rules of S5-01 apply. Use only our app and the system Settings app on the
phone, print no recovery phrase, and remove Docker data and emulator snapshots at the end.

Read first: `nutri-track-app/docs/p2/P2-DESIGN.md` (all of it), `nutri-track-app/docs/ux/UX-FOUNDATION.md`
(3.1, 3.8–3.11, 6.4), and the copy and saved-meal code in `shared` (`DiaryService.copy*`).

## The owner's decisions (implement them as given)

- **Names stay** "coach" and "student". A person can be the coach of someone and that person's student at the same
  time: two relations between the same two phones, for example a married couple who each edit the other's diary.
  P2 blocked a student from accepting an invite of their own coach, because it would have turned the connection
  around. Change that to allow **both relations side by side** on one contact pair, each with its own access.
- **Copying and templates write diary entries at once.** There are no "Ate" buttons and no planned state for these.
  P2's plans with "Ate as planned" stay as they are. This is a different feature.
- **Editing the day must be fast:**
  - removing a dish from today is **one gesture**: a swipe, with Undo;
  - changing grams, the food, or the kcal and macros happens right in the day, in one sheet.
- **Copies are snapshots.** A later change to the source does not change a copy.

## Part 1: fast editing of a day (own diary)

- **Swipe a row left** to delete it, with an Undo snackbar. TalkBack gets a "Delete" action, so it is reachable with
  no gesture. This adds to the existing multi-select delete.
- **Tap a row** to open one edit sheet:
  - **grams**, or servings, or the state "I weighed it: dry/cooked", with live totals;
  - **change the food**: search, keeping the meal, the time and the grams; the snapshot is taken from the new food;
  - **edit kcal, protein, fat and carbs by hand**: this overrides the snapshot and marks the entry "edited" with a
    small marker; "Reset to the food's values" puts it back;
  - **meal**, by moving the entry;
  - **delete**.
- **Meal menu:** "Clear this meal", with Undo.
- **Schema:**
  - Every diary entry gets a stable global id (a UUID) for edits from another phone.
  - It also gets an `author` field: null means me; otherwise the contact who made the change.
  - Add a migration with a migration test, and extend the backup (old backups restore with new UUIDs).

## Part 2: day templates (own diary)

- **"Save day as template"** in the day menu, with a **name** and a short **description**. The template is a
  snapshot of the day's entries per meal (foods, grams, the state, snapshots). Edits by hand are kept.
- **Templates list** in Recipes, next to Saved meals:
  - rename, edit the description, delete with Undo;
  - "Edit template": a day-like editor with the same fast editing as Part 1.
- **Apply a template**, which writes entries at once:
  - **to:** one date; several dates picked in a calendar; "every Monday" (any weekdays) from a date to a date; or
    "for N weeks";
  - **if a day has entries already:** "Add to them" by default, or "Replace them";
  - **before applying**, a one-line preview: "26 days, 2,100 kcal a day";
  - **after**, one Undo for the whole batch (a batch id on the entries), and in the template's history "Applied to
    26 days on Dec 23" with "Remove these entries".
- Applying over 366 days at once is refused with a message.

## Part 3: copying between coach and students

Copy works in both directions, as entries, at once:

- **A student copies from the coach:**
  - A coach can **share their own diary with a student**, per student, with the same levels (off by default), from
    the student's Access tab. This is `day_sync` in the other direction: same message, same limits.
  - The student sees the coach's days read-only, under the coach in Coach and sharing, and can copy an entry, a meal,
    a day or a week **to any dates in their own diary**: the same date picker as templates, add or replace, with
    Undo.
- **A coach copies from a student:**
  - With "Full diary" access, the student's Day tab gets "Copy to my diary" on an entry, a meal, a day or a week.
- **The coach copies their own entries, meals, days, weeks or templates to students:**
  - pick **several students** (multi-select, with search);
  - pick the dates (same picker), then add or replace;
  - send one envelope per student;
  - the result reads "Copied to 3 students · 1 waiting for Anna's phone".
  - This writes into the students' diaries, so it needs Part 4's permission. Students without it are shown but
    disabled: "Anna hasn't allowed editing".

## Part 4: the coach edits the student's diary

- **New permission, given by the student:** "Can edit my diary".
  - It is a separate switch next to the access level. It needs "Full diary" (you can't edit what you can't see), and
    it is off by default.
  - It is offered on the accept screen (unticked) and can be changed in Coach and sharing at any time. Revoking it
    takes effect at once on the student's phone.
  - The accept screen and Coach and sharing say plainly what it allows.
- **What the coach can do in the student's Day view, when allowed:**
  - add entries (search or quick add);
  - change grams, the food, kcal and macros;
  - delete;
  - copy their own entries or days in;
  - **apply their own templates to the student's days**, with the Part 2 rules.
  - Everything uses the same fast editing as Part 1.
- **Protocol:**
  - A new message, `diary_edit`, from coach to student: a batch id and a list of operations, each `add` (with a new
    UUID and the snapshot), `change` (UUID, fields) or `delete` (UUID).
  - The student's phone checks the permission, then applies each operation in one transaction.
  - It answers `diary_edit_result` with, for each operation, applied or skipped and the reason (entry gone,
    permission off, date too far).
  - The coach's view updates from the student's next `day_sync`. Until then the coach sees the change as "sending…",
    and a skipped operation is shown with its reason.
  - Ordering, dedupe, replay and size rules follow P2-DESIGN. Split big batches (a 26-day template) into several
    envelopes and say how in P2-DESIGN.md.
- **On the student's phone:**
  - Entries made or changed by the coach show "Added by Maria" or "Changed by Maria".
  - A banner on the day reads "Maria changed 3 entries today", with "Undo Maria's changes" for that batch.
  - The student can still edit or delete those entries like their own.
  - Offline-only mode on the student's phone holds incoming edits until it is online again; nothing is lost.
- **The server doesn't change:** it is the same relay with new message types inside the encryption. Update
  P2-DESIGN.md: message tables, the threat model (a coach with edit access can write into the diary; the student can
  see and undo every change, and can revoke) and "what the server sees" (unchanged).

## Tests and checks

- **Shared unit tests:**
  - every operation and every skip reason;
  - the permission gate on the student's side, even if a coach's app sends edits without permission;
  - batch undo;
  - template schedules (weekdays, ranges, N weeks, time zones, a DST week);
  - add and replace;
  - mutual coach–student relations between the same two phones;
  - migration and backup round trip.
- **Devices:**
  - **Mutual pair:** the phone and an emulator, each coach and student of the other. Both copy each other's days.
    One edits the other's today (grams, delete, add). One applies a template to the other's next 4 Mondays. Undo
    from the edited side.
  - **One coach with two students** (the phone and one emulator as students, a second emulator as coach): copy a
    day to both at once.
  - **Day editing:** swipe to delete with Undo on my own diary.
- EN and RU, 200 % font, and TalkBack labels via the accessibility tree.
