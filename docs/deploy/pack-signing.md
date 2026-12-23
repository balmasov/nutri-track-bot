# The signing key of the food packs

The app downloads its offline food databases ("packs") from our server and, when the server cannot be reached,
from the GitHub release `packs-latest` of this repository. It must be able to tell that a pack is ours whichever
host hands it out. So the list of packs (the manifest) is signed, and the app takes a pack only when

1. the signature of the manifest is valid for one of the two public keys built into the app, and
2. the downloaded file has the SHA-256 that the signed manifest names.

One Ed25519 key signs in both places: the weekly workflow [`packs.yml`](../../.github/workflows/packs.yml) and
the server.

## Where the keys are

| What | Where | Secret? |
|---|---|---|
| Public keys, the current one and the next one | [`nutri-track-bot/src/main/resources/packs/signing-keys.txt`](../../nutri-track-bot/src/main/resources/packs/signing-keys.txt), and the same two in the app (`PackSigningKeys.kt`; a test of the app compares them with that file) | No |
| Private key in use ("current") | GitHub Actions secret `PACK_SIGNING_KEY`, and `APP_PACKS_SIGNING_KEY` in the server's `.env` | **Yes** |
| Private key for later ("next") | Only with the owner, offline. It is not on GitHub and not on the server | **Yes** |

Neither private key is in the repository, and none may ever be. On the owner's computer they were created as
`IdeaProjects\myAPP\kept\signing\pack-signing-current.pem` and `pack-signing-next.pem`. Copy both to a place that
is not that computer (a password manager takes them as a note: a key is five lines of text).

## Setting the key (once)

GitHub, from the folder with the key, in Git Bash or PowerShell:

```sh
gh secret set PACK_SIGNING_KEY --repo balmasov/nutri-track-bot < pack-signing-current.pem
```

Then start the workflow by hand once (Actions → Packs → Run workflow) and look at its summary: it lists the packs
and says "Signed: yes". From then on it runs every Sunday.

The server, in `.env` next to `docker-compose.yml`. The value is the one line between the `BEGIN` and `END`
lines of the file:

```sh
APP_PACKS_SIGNING_KEY=MC4CAQAwBQYDK2VwBCIEI...
```

then `docker compose up -d` and, so the packs that are already there get their signature without waiting for
Sunday:

```sh
docker compose run --rm importer --sign-packs
curl -s http://localhost:8080/api/app/v1/packs/manifest | grep -c '"signature"'    # 1
```

Without the key the server works as before, but its manifest has `"signed": null` and an app that checks
signatures installs nothing from it. A key that is not one of the two in `signing-keys.txt` is refused with an
error: it would produce packs no app takes.

## Making a key

Only needed for a rotation (below) or to start over. Any computer with OpenSSL 1.1.1 or newer:

```sh
openssl genpkey -algorithm ed25519 -out pack-signing-new.pem
# The public key in the form of signing-keys.txt (raw 32 bytes, base64url without padding):
openssl pkey -in pack-signing-new.pem -pubout -outform DER | tail -c 32 | base64 | tr '+/' '-_' | tr -d '='
```

## Rotation: when the current key leaked, or is lost

The app accepts two keys so that a key can be replaced without a day on which no installed app can update its
packs: every app that is out there already trusts the next key.

1. **Switch the signing to the next key.** Put `pack-signing-next.pem` into the secret `PACK_SIGNING_KEY` and into
   `APP_PACKS_SIGNING_KEY` on the server (as above), run the workflow by hand and `--sign-packs` on the server.
   Every installed app accepts the new signatures at once. The packs keep their versions; nothing is downloaded
   again.
2. **Make a new "next" key** (above) and keep its private half offline.
3. **Change the public keys** in `signing-keys.txt` and in the app's `PackSigningKeys.kt`: the old "next" becomes
   "current", the new key becomes "next". The leaked key is gone from both.
4. **Release the app.** Until a phone has that update it still accepts the leaked key. That is why step 4 should
   follow quickly after a leak, and why the oldest supported app version (`APP_MIN_SUPPORTED_VERSION_CODE`) should
   then be raised to that release: older apps stop asking the server and ask the user to update.

What a leaked key allows, and what not: somebody who has it **and** can put files in front of the app could give
it a food database with wrong numbers. For that they would also need our server, our domain or this GitHub
repository, because the app downloads packs from nowhere else and only over HTTPS. A pack is data, not code: it
cannot run anything on the phone, and it cannot touch the diary, recipes or the user's own products.

If only the **next** key leaked: make a new one, replace it in both key lists, release the app. Signing is not
affected.

If the **GitHub repository** was taken over (and with it the releases): the signature is what protects the
phones. The attacker has the secret only if they could read it from a workflow, so treat the current key as leaked
and rotate.

## What the signature covers

The signed text is a JSON document with every pack's name, version, sizes, SHA-256, row counts, licence texts and
the lowest app database version that can read it (`SignedPackManifestContent` in
[`docs/api/app-food-api.yaml`](../api/app-food-api.yaml)). It holds no address. The signature is Ed25519 over the
line `nutritrack-pack-manifest-v1` followed by exactly those bytes, so it can never be mistaken for a signature of
something else made with the same key. The server and the release hand out the same object
(`{"manifest": …, "signature": …}`): as the field `signed` of `GET /api/app/v1/packs/manifest`, and as the asset
`manifest.signed.json`.

An old signed manifest stays valid for ever: somebody in the position described above could hand out last
month's packs again. The app does not replace an installed pack with an older one (it compares the build time
inside the signed manifest), so the worst case is no update.
