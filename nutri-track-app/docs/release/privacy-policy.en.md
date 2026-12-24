> **Draft for review.** A copy of `nutri-track-bot/src/main/resources/privacy/policy_en.md`, which the server shows at `/privacy`. `{{contact}}` is `PRIVACY_CONTACT_EMAIL`.

# NutriTrack privacy policy

NutriTrack is a food diary for your phone. Your diary, recipes, goals and settings are stored on your phone. There is no
account. The app has no ads, no analytics and no software from advertising or analytics companies.

This page says what leaves your phone, when, and what happens to it.

## What stays on your phone

- Your diary, recipes, saved meals, cookware, goals, reminders and settings. They leave it only if you share with a coach,
  link your own phones or use a backup, as described below.
- Camera pictures. When you scan a barcode or a QR code, the phone reads the picture itself. The app does not save the
  picture and does not send it.
- Crash reports. If the app stops unexpectedly, it writes a report on your phone. Nobody gets it unless you choose to
  share it.

## What the app sends to our server

**When you look up food.** If a food or product is not on your phone, the app sends the text you typed or the barcode
number to our server and gets the matching foods back. When you download a food database, the app asks for that file. The
app may also ask which app versions the server supports.

These requests carry no name, no account and no device identifier. Our server does not write the search text, the barcode
or your IP address to its logs. It keeps your IP address in memory for a short time to limit how many requests one address can make,
and does not store it.

If our server does not know a barcode, it may ask Open Food Facts (openfoodfacts.org), a public food database. Open Food
Facts then sees our server and the barcode, not you.

Our server keeps a list of the barcodes it was asked for, with how often and when each was last asked for, so that we know
which products are missing. The list has no information about who asked.

**In offline-only mode** (More → Food databases) the app sends nothing at all.

## When our server can't be reached

The app then has two other places to ask. It uses them only in that case, and never in offline-only mode.

**GitHub.** If you choose to download a food database while our server can't be reached, the file comes from GitHub
(github.com). GitHub then sees your IP address and which file is downloaded, as with any download from it. The app checks
that the file is ours before it uses it.

**Open Food Facts.** If you look up a barcode or a food name while our server can't be reached, the app asks Open Food
Facts (openfoodfacts.org) itself. Open Food Facts then sees your IP address, the barcode or the text you looked up, and
the name and version of the app. Nothing else is sent: no name, no account and no device identifier. The app tells you
the first time this happens. You can turn it off in More → Privacy ("Look up Open Food Facts directly when our server is
down"); such a lookup then ends with a message that the server couldn't be reached.

What GitHub and Open Food Facts do with these requests is described in their own privacy policies.

## Coach features (off until you turn them on)

A coach and a student can exchange meal plans and, if the student agrees, diary data. This is off until you turn on coach
features or accept a coach's invite. The app tells you what will be sent before anything is sent.

The messages are encrypted on your phone and can only be read on the other person's phone. Our server passes them on and
cannot read them. To do that, it sees and stores:

- a random ID for your phone and two public keys, and a random number for the installation of the app;
- which ID sends a message to which ID, when, and its size;
- the encrypted message until the other phone has picked it up, at most 30 days;
- invites, without the coach's name, until they are used, at most 7 days;
- the day your phone last connected, and how much data it sent today.

It does not see names, foods, numbers from your diary, plans or goals.

What you share with a coach is stored on the coach's phone. If you stop sharing or leave your coach, the coach's app
deletes your diary data the next time it connects. We cannot control what a person wrote down or photographed before.

## Sync between your own phones (off until you turn it on)

You can link up to five of your own phones or tablets, so that they keep one diary. This is off until you turn it on, and
the app tells you before that what our server will see.

The linked phones send each other your diary, saved meals, recipes, cookware, the products you added, your serving weights
and goals, and the names you give the phones. The connection with a coach or students, meal plans, reminders and settings
are not synced.

These messages are encrypted on your phone and can only be read on your other phones. Our server passes them on and cannot
read them. It sees and stores the same as for coach features, without the invites: the random ID, the public keys and the
installation number of each phone, which ID sends a message to which ID, when, and its size, the encrypted message until
the other phone has picked it up (at most 30 days), and the day each phone last connected and how much data it sent today.
It is not told that the phones belong to one person, but it can see that they write to each other.

Phones are linked with a QR code that one phone shows and the other scans after you unlock it with your screen lock. The
code is not sent to our server.

If you remove a phone, or stop syncing on it, it and your other phones send each other nothing more. What is already on a
phone stays there until you delete it or uninstall the app.

## Backups of your phone

If backup is turned on in your phone's Android settings, Android may save a copy of your NutriTrack diary to your Google
account. Google runs that backup, not us, and we have no access to it. You can turn it off in your phone's settings.

The app can also save a copy to a place you choose, for example a folder or a cloud drive. That copy goes only there.

## How long our server keeps data, and how to delete it

- **Food search and barcodes:** nothing that points to you is stored, so there is nothing to delete. For a lookup that
  went to Open Food Facts, or a download that came from GitHub, their own policies apply.
- **Coach features:** "Turn off coach features" (for a coach) and "Stop and leave coach" (for a student) in More → Coach
  and sharing delete your ID from the server, with your keys, invites and the messages waiting for you. If your phone does
  not connect for 180 days, the server deletes them by itself. Messages you sent stay until the other phone picks them
  up, at most 30 days. If your phones are linked, the ID stays for the sync until you stop that too.
- **Sync between your phones:** "Stop syncing this phone" in More → Devices and sync, or removing the last linked phone there,
  deletes this phone's ID from the server, with its keys and the messages waiting for it. If this phone also uses coach
  features or has a coach, the ID stays for them until you turn them off too. The 180 days and the 30 days above apply here
  as well.
- **Backups of the server:** we keep copies of the server's database so that we can repair it, for up to 5 weeks. Data
  you deleted can remain in those copies until they are replaced.
- **On your phone:** uninstalling the app deletes everything the app stored on it. Copies you saved elsewhere stay.

## Permissions

- **Camera:** to scan barcodes, invite codes and the code of your other phone. Asked when you first open the scanner. You
  can type a barcode instead.
- **Notifications:** for reminders you turn on.
- **Internet:** for the requests described above.

## Selling and sharing

We do not sell data and do not give it to advertisers. The food data in the app comes from USDA FoodData Central and Open
Food Facts. USDA gets no data from the app. Open Food Facts and GitHub get only what is described under "When our server
can't be reached".

## Changes

If this policy changes, the new version appears on this page with a new date.

## Contact

Questions about privacy: {{contact}}
