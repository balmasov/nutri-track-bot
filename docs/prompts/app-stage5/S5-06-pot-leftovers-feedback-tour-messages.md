# S5-06: pot leftovers over several days, feedback by email, statistics, feature tour, messages from us, notification settings

Base: `mobile-app` after S5-03 (on top of its last PR if it isn't merged yet), and `master` for the server part.
Server PRs go into `master` and app PRs into `mobile-app`, one PR per part, stacked. Don't merge. Work without asking
me. Decisions go into `nutri-track-app/docs/S5-06-NOTES.md` as "Decided: X, because Y. Confirm or change.", with a
morning summary on top. The phone, disk and clean-up rules of S5-01 apply. Follow `docs/ux/UI-UX-RULES.md` for every
new screen: 48 dp targets, TalkBack labels, 200 % font, EN and RU, no red or green on intake, Undo instead of
confirmations.

Out of scope, later:
- photos and the "homemade / restaurant" label (they come with AI calorie estimation);
- donations;
- push notifications (we don't build them at all).

## Part 1: a pot of food eaten over several days

Today a batch recipe knows the cooked weight. Add **leftover tracking by weighing the pot again**:

- **After cooking,** the recipe remembers "pot with food" = the gross weight, with the pot (cookware) known, so the
  food weight is also known.
- **Taking a portion:** "Take a portion" → "Weigh the pot now" → the user types the new gross weight → portion =
  previous gross − new gross. The portion is logged with the recipe's nutrients per gram. Typing the portion's own
  weight directly stays possible.
- **The remainder:**
  - the recipe card shows what is left ("about 640 g left, from Sunday");
  - "Finished" closes the pot;
  - "Threw away the rest" closes it without logging.
- **Moving to another container:** "Moved to another container" asks for the new container (cookware or a weight)
  and keeps going.
- **Edge cases:**
  - a new gross weight that is higher than the last one (someone added food or water): ask "Added something?"
    → either a correction of the last reading, or added water. Water changes the weight, not the nutrients; record it
    in the notes as a decision;
  - a weight below the pot's own weight: show an inline error.
- **Several open pots at once,** listed in the add-food screen under "Open pots" with what's left. This is the
  fastest path to log a portion.
- **Logging a portion:**
  - one diary entry per portion, with an Undo snackbar;
  - Undo restores the last reading;
  - editing or deleting that entry later updates the remainder.
- Unit tests for the math (`RecipeMath` style); a UI test for take portion → Undo → remainder.

## Part 2: feedback by email

- **More → "Send feedback"** opens the user's email app (`ACTION_SENDTO` with `mailto:`) and pre-fills:
  - the subject "NutriTrack feedback";
  - a body template with lines the user can delete before sending: app version and versionCode, Android version,
    device model, app language;
  - nothing else: no diary data and no ids.
  The user sees everything before sending.
- **The address comes from a build property** `FEEDBACK_EMAIL` (`local.properties` or a CI secret). It is **not**
  committed to the repo. Without it, the item is hidden. Note in the README how to set it.
- **No email app:** show a sheet with the address and "Copy".
- **The crash report viewer** gets "Send by email" with the same address, attaching the report text **only after**
  the user taps it and sees the preview.

## Part 3: statistics

On the report screen, three views, all from data on the phone:

1. **Planned days.** Future days that already have entries (templates, copies from a coach) show their totals. The
   week view shows planned vs eaten.
2. **Trends:**
   - 4 weeks, 3 months and 12 months: average kcal per day and macros per day;
   - the share of days with entries;
   - a bar chart with a goal mark (no rings: VIZ-01);
   - days with unknown values count as "at least" (LOG-08).
3. **Projection:**
   - "At your 4-week average, the next 30 days ≈ N kcal (≈ M per day)", and the same against the goal;
   - neutral words only, with no "good / bad", no colours on intake and nothing about body weight (we don't collect
     it);
   - hidden until there are at least 14 days with entries.
   - It lives behind a switch in Settings → Report, **off by default**. Note why: ETH rules, and the owner asked for
     it.
- Tests for the aggregation (empty days, unknown values, time zone and DST), and screenshots at 200 % for the notes.

## Part 4: feature tour on first launch

- **Replace the single welcome screen with a short tour, 4–6 cards:**
  - log by search or scan;
  - raw vs cooked weight;
  - batch recipes and open pots;
  - templates and copying;
  - coach/student (one card);
  - privacy: data stays on the phone.
  Each card has one sentence and a simple illustration (vector, our own; no stock art).
- **"Skip" on every card skips the whole tour.** "Next" and "Done". Swipe and buttons both work (NAV-08).
- **Shown once.** It can be replayed from More → "Feature tour".
- The welcome step's existing choices (language, units, offline-only) stay. Put them after the tour or in the
  first card, whichever is shorter. Write the decision in the notes.
- TalkBack reads each card; a UI test covers skip and complete.

## Part 5: messages from us (server + app)

**What it is:** I write announcements (updates, news, planned server work) and every user sees them.

- **Server (`master`):**
  - a Flyway table `app_message`: id, created_at, published_at, expires_at (nullable), min/max versionCode
    (nullable), title and body in EN and RU (plain text with links; no HTML), priority `normal` | `important`;
  - `GET /api/app/v1/messages?since=<id>` returns published, unexpired messages for the caller's versionCode. No user
    id, no tracking, cacheable;
  - **posting:** a CLI command in the server image, `--post-message <file.json>`, plus `--list-messages` and
    `--unpublish <id>`. No admin web UI and no open admin endpoint. Document it in `docs/deploy/RUNBOOK.md` with an
    example file.
  - Tests: an IT for post → list → fetch since → expire → unpublish.
- **App (`mobile-app`):**
  - **an icon at the top left of the main screens** (a megaphone or a bell, our own) appears **only when there is an
    unread message, and stays lit until tapped**. Tapping opens the "Messages" screen; opening it marks them as read
    and the icon goes away;
  - the screen keeps old messages (newest first);
  - TalkBack: "1 new message from NutriTrack";
  - `important` messages also show a banner on the diary once, which the user can dismiss;
  - **fetching:** with the existing periodic work and on app start, at most every 6 hours, only when server features
    are on. Never in offline-only mode, where the icon never appears;
  - **this is not a notification:** no system notification for messages (see Part 6);
  - the text is shown in the app language (falling back to EN). Links open in the browser after a tap.

## Part 6: notifications: reminders only, all off by default

- **There are no push notifications.** The only notifications are the user's own **reminders to log** (local, as
  today) and, if they already exist, coach/student events from polling.
- **All notifications are off by default.**
  - Check every existing notification and channel, and change any default that is on.
  - Ask for the Android 13+ permission **only when the user turns a reminder on**, never at first launch.
- **Settings → "Notifications"** has one switch per type:
  - meal reminders: times per meal; the "skip if already logged" behaviour that exists today;
  - weekly report ready;
  - coach/student events, if they exist.
  Each switch shows the permission state, and "Open system settings" when the permission is denied.
- Reminder wording is neutral (ETH rules) and inexact ("around 13:00", NTF-05).
- Tests: a fresh install posts no notification and requests no permission; turning a reminder on requests the
  permission once.

## Checks

- Server: `mvn verify`. App: full CI, green, no skipped tests.
- On the phone:
  - cook a test recipe, take two portions on "different days" (change the clock in the emulator only, never on the
    phone), Undo one, finish the pot;
  - send feedback up to the email app's compose screen and stop there: **don't send**;
  - the tour: skip it, then replay it;
  - post a message on the local server; the icon lights up, then goes away after tapping;
  - a fresh install has no notifications on.
- Clean up Docker, the emulators and build outputs at the end, and write the free disk space.
