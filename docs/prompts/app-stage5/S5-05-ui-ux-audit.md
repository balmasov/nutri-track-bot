# S5-05: UI/UX audit against the rulebook

Rulebook: `docs/ux/UI-UX-RULES.md` (200 rules, IDs such as `ACC-03`; each rule has a check, a pass criterion, a
severity and sources). Read it in full first, then `nutri-track-app/docs/UX-FOUNDATION.md`. Base: `mobile-app` with
everything from S5-02, S5-03 and S5-04 merged (if a PR is still open, audit on top of the last one and say so).

This session **audits first and fixes second**. Work without asking me. Decisions go into
`nutri-track-app/docs/S5-05-NOTES.md` as "Decided: X, because Y. Confirm or change.", with a morning summary on top.
The phone, disk and clean-up rules of S5-01 apply: only our app and system Settings on the phone, nothing else.

## Precedence

- **Owner decisions in the S5-0x prompts win over the rulebook and over UX-FOUNDATION.** Two are already applied in
  the rulebook:
  - NAV-07: row swipe deletes with Undo, and the day changes from the date header;
  - conflict #17: the coach can edit with the "Can edit my diary" permission.
- If you find another clash, audit against the owner's decision, write the clash in the notes, and propose the
  matching edit to the rulebook and to UX-FOUNDATION in the same PR. Don't silently pick a side.
- **Rules tagged REC are recommendations:**
  - a failed REC rule is reported, but at most Minor unless it causes real harm;
  - list them separately so I can accept or reject each one.

## Part 1: the audit (one PR into `mobile-app`: documents and screenshots only, no code)

- **Devices and configurations:** use the rulebook's device and configuration matrix:
  - the phone;
  - one phone emulator and one tablet or foldable emulator;
  - EN and RU, light and dark;
  - font 100 % and 200 % with the largest display size;
  - TalkBack on for the core flows;
  - animations off;
  - airplane mode / offline-only.
- **Walk every screen in the appendix order:**
  - diary;
  - add food / search;
  - amount sheet;
  - scanner and label entry;
  - recipes;
  - report;
  - settings, privacy and backup;
  - coach screens;
  - onboarding;
  - notifications.
- **Run each rule's check as written.** Code-level checks (contentDescription, edge-to-edge insets, network calls in
  offline-only, the Data safety facts) are done in code and with `uiautomator dump` / a traffic capture as the rule
  says.
- **Output** `nutri-track-app/docs/audit/UI-UX-AUDIT.md`:
  - a summary table: rule ID · pass / fail / not applicable / not checked (with the reason) · severity · screen;
  - one finding per failed rule, in the rulebook's finding template: rule ID, severity, screen, device and
    configuration, steps, expected, actual, screenshot path, a suggested fix and its size (S/M/L);
  - findings ordered Blocker → Major → Minor → Polish;
  - "Top 10 to fix first", chosen by the harm to users, not by ease.
- **Screenshots** go in `nutri-track-app/docs/audit/shots/`:
  - PNG, deviceScaleFactor 1, cropped to the problem;
  - only screens of our app;
  - no real personal data: use the test identity and test foods.
  Keep the folder small (under 20 MB); compress if needed.
- Every rule is accounted for: the summary table has all 200 IDs.

## Part 2: fixes (stacked PRs into `mobile-app`, after the audit PR)

- **Fix every Blocker and Major** in small, themed PRs:
  - accessibility;
  - layout / edge-to-edge / 200 %;
  - forms and input;
  - states (empty / loading / offline / error);
  - privacy texts;
  - localization;
  - coach screens.
  Each PR lists the rule IDs it closes and has before and after screenshots.
- **Fix Minor and Polish** where a fix is small (S). List the rest as GitHub issues with the label `ux-audit`, one
  issue per rule, body = the finding.
- **Anything that changes a product decision or a privacy promise is not fixed:**
  - the age audience;
  - very low goals;
  - the Data safety answers;
  - the Washington health-data question;
  - Auto Backup wording beyond what the rulebook demands.
  Put each one in the notes as a question for me, with the options and your recommendation.
- Add or extend tests where a rule can be checked automatically:
  - touch target ≥ 48 dp and contentDescription on icon buttons (Compose UI tests or a lint check);
  - no clipped text at 200 % on the main screens (screenshot tests, if the project has them; otherwise note it);
  - offline-only makes zero network requests (the existing NoOtherHostsTest pattern).
- After the fixes, run the audit's checks again for every rule that failed, and update the summary table with
  "fixed in #NN" or "still failing".

## Checks

- Full app CI, green, no skipped tests.
- On the phone, with TalkBack on, the six core flows of ACC-03 pass.
- Clean up the emulators, Docker and build outputs at the end, and write the free disk space.
