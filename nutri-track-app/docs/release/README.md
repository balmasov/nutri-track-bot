# Release folder

Everything the Google Play listing needs, ready to copy. The steps on the server are in
[`docs/deploy/RUNBOOK.md`](../../../docs/deploy/RUNBOOK.md).

| File | For |
|---|---|
| [`store-listing.md`](store-listing.md) | App name, short and full description, feature graphic text, alt texts, release notes (EN and RU) |
| [`play-console-forms.md`](play-console-forms.md) | Every declaration under "App content": Data safety, health apps, content rating, audience and the rest, each answer with its reason |
| [`privacy-policy.en.md`](privacy-policy.en.md), [`privacy-policy.ru.md`](privacy-policy.ru.md) | **Draft.** The same text the server shows at `/privacy` |
| [`graphics/`](graphics) | App icon for the store (512 × 512) and the feature graphic (1024 × 500, EN and RU), drawn by `tools/store_icon.py` and `tools/store_feature_graphic.py` |
| [`screenshots/`](screenshots) | Store screenshots: phone, 7-inch and 10-inch tablet, EN and RU, with made-up data, taken by `tools/store_screenshots.py` |

## Before the first upload (only you can do these)

1. **Google Play developer account.** A personal account made after 13 November 2023 must first run a **closed test with
   at least 12 testers for 14 days in a row**; only then can it ask for production. So invite the testers early: this is
   the longest wait of the whole release.
2. A domain and a server ([runbook](../../../docs/deploy/RUNBOOK.md)). The release build needs its address.
3. Read the privacy policy, change what you don't agree with, choose the contact address, and set
   `PRIVACY_CONTACT_EMAIL` and `PRIVACY_POLICY_DATE` on the server. Play needs the working address
   `https://<your domain>/privacy`.
4. Back up the upload key and its passwords ([README, "Release build"](../../README.md)).
5. The camera checks on a real phone.

## When something changes

The policy, the Data safety form and the Privacy screen say the same three times. A change of what the app sends or what
the server keeps changes **all** of them: `nutri-track-bot/src/main/resources/privacy/`, the copies here, the form in Play
Console, and More → Privacy.
