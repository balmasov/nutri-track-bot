# S4-01 notes: coach and student (P2), end-to-end encrypted

## Morning summary

_In progress. This section is rewritten after every part._

### Devices

- **The phone was not reachable** at the start of the run (2026-12-16 evening): `adb devices` was empty after
  restarting adb, Windows listed no phone on USB and no wireless-debugging device was announced. The run therefore
  uses two emulators (coach and student). Every check that the prompt wanted on the phone is in "Hand tests" below.

### PRs (merge order)

| # | Part | PR | Branch | Base | CI |
|---|---|---|---|---|---|
| 1 | Design doc (this notes file) | – | `feat/app-p2-design` | `mobile-app` | – |

### Hand tests for you

_Filled in as parts finish._

### Open questions (most important first)

1. **Binding the student's keys to the invite.** Decided: the coach opens `invite_accept` with the box key the
   server reports for the sender and accepts it only with a valid `proof` keyed by the invite token
   (`P2-DESIGN.md` §2.3), because `crypto_box_easy` needs the sender's key before the coach can know it, and without
   the proof a server could swap keys at that moment. Confirm or change.
2. **Reading an invite before consent.** Decided: opening a link fetches the encrypted invite from the server
   (`GET /invites/{id}`) to show "Maria wants to be your coach", before "Start sharing"; that request carries only the
   token's hash and no device id, and the device registers only on "Start sharing". Because the accept screen
   (3.11) must show the coach's name. Confirm or change.

## Log per part
