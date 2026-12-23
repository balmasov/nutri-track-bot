# Play Console forms

Google's pages were read on **2026-12-22**. Each answer has its reason from the code. Answers marked **Your call** are
judgements where Google's text is not clear; the suggestion is the stricter or the more honest one.

## Data safety

[Google's help page](https://support.google.com/googleplay/android-developer/answer/10787469)

### Overview questions

| Question | Answer | Why |
|---|---|---|
| Does your app collect or share any of the required user data types? | **Yes** | The food search sends what the user types to our server. "Collected" means "sent off the device", even if it isn't stored |
| Is all of the user data collected by your app encrypted in transit? | **Yes** | The release build accepts only an `https` server address, and plain HTTP is switched off in its network settings. The same holds for the two other hosts (S5-02): a release build takes only `https://github.com/…` for pack downloads and only `https://world.openfoodfacts.org` for direct lookups |
| Which account creation methods does your app support? | **My app does not allow users to create an account** | No name, email or password anywhere. **Your call:** coach features make a random ID with keys on the phone. Google defines an account as an identity with a way to sign in "such as a password"; the page says nothing about keys. The user never sees or types it, so the suggestion is "no account" |
| Do you provide a way for users to request that their data is deleted? | **Yes** | More → Coach and sharing → "Turn off coach features" or "Stop and leave coach" deletes the ID, keys, invites and waiting messages from the server at once; for linked phones it is More → Devices and sync → "Stop syncing this phone". Without any action the server deletes them after 180 days. Link: `https://<your domain>/privacy` |

### Data types: two are collected

| Type | Collected | Shared | Processed ephemerally | Required or optional | Purposes |
|---|---|---|---|---|---|
| **App activity → In-app search history** | Yes | **Yes** (S5-02, see below) | **No** | Optional | App functionality |
| **Device or other IDs → Device or other IDs** | Yes | No | No | Optional | App functionality; Fraud prevention, security, and compliance |

**In-app search history** is the food names and barcodes the user looks up.
- *Not ephemeral:* the search text is used in memory only, but the server keeps a count per barcode (`barcode_request`),
  without who asked. **Your call:** the form has one answer for both. "No" says more than needed about the search text and
  is the safe answer.
- *Optional:* in offline-only mode (More → Food databases) nothing is sent.
- *Shared: yes, since S5-02.* **Your call.** While our server cannot be reached, a barcode or a food name the user looks
  up goes from the phone straight to Open Food Facts, which then sees the phone's IP address with it. That is a transfer
  to a third party, and Google's exemptions fit it badly: the lookup is the user's own action, but the app says where it
  went only at that moment (one line, the first time) and does not ask for consent first. The stricter answer is "Yes",
  with the purpose "App functionality". To answer "No" honestly, either build the app with an empty `OFF_DIRECT_URL` (no
  direct lookup at all) or show the notice and ask before the first one.
- When our server itself asks Open Food Facts for a barcode it doesn't know, that is not sharing: Open Food Facts sees
  our server and a product number, nothing about a person, and Google exempts anonymous data.
- A food database downloaded from GitHub while our server cannot be reached (S5-02) is no data type of the form: GitHub
  sees the IP address and the file's name, and the file is the same for everyone. The privacy policy says it.

**Device or other IDs** is the random relay ID with two public keys and an installation number, made only when the user
turns on coach features, accepts an invite or turns on the sync between their own phones.
- *Not ephemeral:* stored until the user turns the feature off, or for 180 days without a connection.
- *Security purpose:* the limits against abuse count per ID.
- It isn't Android's device ID or the advertising ID; the app reads neither.

### Data types that are not collected, and why

| Type | Why not |
|---|---|
| Health info, Fitness info | The diary, goals and recipes stay on the phone |
| Messages, Name, Other user-generated content | What coach and student send each other (plans, diary days, names) is end-to-end encrypted, and only their two phones have the keys. Google exempts exactly this. The same holds for the diary that a person's own linked phones send each other |
| Photos and videos | Camera frames are decoded on the phone and never saved or sent |
| Crash logs, Diagnostics | A crash report stays on the phone until the user shares it with an app they choose |
| Location | No permission. The server uses the IP address in memory to limit requests and doesn't derive a place from it. GitHub and Open Food Facts see the IP address of a request that goes to them (S5-02); the app sends them no location |
| Files, Contacts, Calendar, Audio, Financial info, Web browsing | Never read. Backup and CSV files go only where the user puts them |

Android's own backup to the user's Google account is made by the system and not by the app's developer. The privacy policy
explains it.

**What the server sees about coach and sync messages** besides the ID: who sends to whom, when, and the padded size. Google's list
has no type for that. It belongs to the ID and is written out in the privacy policy.

## Health apps declaration

[Google's help page](https://support.google.com/googleplay/android-developer/answer/14738291). Every app has to fill it in.

| Question | Answer |
|---|---|
| Health features | **Nutrition and weight management** only: food diary, goals, meal plans |
| Medical features, medical device | None. The app doesn't diagnose, treat or advise. It says so in About and in the store description |
| Health Connect or body sensors | Not used, no such permission |
| Human-subjects research | No |

What the [health policy](https://support.google.com/googleplay/android-developer/answer/16679511) asks for:

| Requirement | Where it is |
|---|---|
| "Not a medical device and does not diagnose, treat, cure, or prevent any medical condition" in the description | Last paragraph but one of the description |
| A reminder to ask a health professional | Same paragraph; also More → About |
| Privacy policy on the store page **and** in the app | Play Console field; More → About and More → Privacy |
| The policy is a public web page, not a PDF | `/privacy`, no login |

## The other declarations

| Form | Answer | Why |
|---|---|---|
| Privacy policy | `https://<your domain>/privacy` | |
| Ads | No ads | No ad library; `NoOtherHostsTest` fails when an advertising, analytics or crash-report library is added |
| App access | **All functionality is available without special access.** Add this note: "Coach features need a second phone: More → Coach and sharing → Turn on coach features on phone A, then invite phone B with the QR code. No account or password is needed." | Reviewers otherwise can't see where the coach features are |
| Content rating | Category "Utility, productivity, communication or other". No violence, sexuality, language, drugs or gambling. **Users can interact: yes** (coach and student exchange plans and notes, by invitation only). Shares location: no. Purchases: no | Expect the lowest rating with the note "Users interact" |
| Target audience | **18 and over** | **Your call.** Calorie goals and coaching are meant for adults, and an audience under 18 brings extra rules. The app itself doesn't ask for an age |
| News app, government app, financial features | No | |
| Advertising ID | **No** | The app has no `AD_ID` permission |
| Sensitive permissions | None to declare | `CAMERA`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED` and `INTERNET` need no form. `WAKE_LOCK`, `ACCESS_NETWORK_STATE` and `FOREGROUND_SERVICE` come with Android's WorkManager library (it downloads the food databases); the app declares no foreground service type, so that form doesn't apply. Exact alarms and "all files" aren't used |
| Encryption export (US) | The app uses standard encryption (libsodium) to protect users' messages | **Your call.** Play asks you to confirm that you follow US export law. Read the help text next to that box and decide yourself; this is a legal question that the code can't answer |

## Graphics

| Asset | Rule | File |
|---|---|---|
| Icon | 512 × 512, 32-bit PNG, up to 1 MB | made from the app icon |
| Feature graphic | 1024 × 500, PNG or JPEG without transparency | text in [`store-listing.md`](store-listing.md) |
| Phone screenshots | 2 to 8; each side 320 to 3,840 px, long side at most 2.3 × the short one | `screenshots/phone-en`, `screenshots/phone-ru` |
| Tablet screenshots, 7 and 10 inch | up to 8 each, at least 4 to be shown well; sides 1,080 to 7,680 px, 16:9 or 9:16 | `screenshots/tablet7-*`, `screenshots/tablet10-*` |

## Target SDK

New apps and updates must target **Android 16 (API 36)** since 31 August 2026
([Google's page](https://support.google.com/googleplay/android-developer/answer/11926878), read on 2026-12-22). The app
targets 36.
