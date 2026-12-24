#!/usr/bin/env python3
"""Replaces the basic food pack that comes inside the app (README "The pack inside the app").

    python3 tools/update_bundled_pack.py --packs-dir <APP_PACKS_DIR of a server>
    python3 tools/update_bundled_pack.py --manifest manifest.json --file generic-2026-12-27.1.sqlite.gz

The first form reads a server's pack folder (`manifest.json` and `generic/<version>.sqlite.gz`). The second takes a
manifest as `GET /api/app/v1/packs/manifest` answers it, or the `manifest.json` of the GitHub release
`packs-latest`, and the pack file beside it.

Writes two files into `composeApp/src/commonMain/composeResources/files/packs`: `generic.pack`, the published
`.sqlite.gz` file byte for byte (under a name the Android build does not unpack), and `generic.json`, its entry of
the manifest. The file is checked against the entry first (size
and SHA-256); nothing is written when they do not fit. Run the app's tests afterwards: `BundledPackFileTest` installs
the new pack with this version of the app. Python 3.9+, no packages, no network.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

PACK = "generic"
TARGET = Path(__file__).resolve().parent.parent / "composeApp/src/commonMain/composeResources/files/packs"
# What the app and a reader of the repository need; a server's own notes (its path, its fingerprint) stay out.
KEPT = ["name", "version", "builtAt", "size", "uncompressedSize", "sha256", "rowCounts", "sourceReleases", "licence",
        "licenceUrl", "licenceNotice", "attribution", "minAppSchemaVersion"]
# The APK grows by the file. BundledPackFileTest has the same limit.
MAX_BYTES = 4_000_000


def fail(message):
    print(f"update_bundled_pack: {message}", file=sys.stderr)
    sys.exit(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--packs-dir", type=Path, help="a server's pack folder (APP_PACKS_DIR)")
    parser.add_argument("--manifest", type=Path, help="a pack manifest (JSON)")
    parser.add_argument("--file", type=Path, help="the basic pack's file, with --manifest")
    args = parser.parse_args()
    if args.packs_dir and not (args.manifest or args.file):
        manifest_path = args.packs_dir / "manifest.json"
    elif args.manifest and args.file and not args.packs_dir:
        manifest_path = args.manifest
    else:
        parser.error("give --packs-dir, or --manifest with --file")

    if not manifest_path.is_file():
        fail(f"no manifest at {manifest_path}")
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    entry = next((p for p in manifest.get("packs", []) if p.get("name") == PACK), None)
    if entry is None:
        fail(f"the manifest has no {PACK} pack")
    missing = [key for key in ("version", "builtAt", "size", "sha256") if key not in entry]
    if missing:
        fail(f"the manifest's {PACK} entry has no {', '.join(missing)}")

    file = args.file or args.packs_dir / PACK / f"{entry['version']}.sqlite.gz"
    if not file.is_file():
        fail(f"no pack file at {file}")
    data = file.read_bytes()
    if len(data) != entry["size"]:
        fail(f"{file.name} has {len(data)} bytes, the manifest says {entry['size']}")
    if hashlib.sha256(data).hexdigest() != entry["sha256"].lower():
        fail(f"{file.name} does not have the SHA-256 of the manifest")
    if len(data) > MAX_BYTES:
        fail(f"the pack has {len(data)} bytes, more than {MAX_BYTES}: that is a decision about the APK's size, "
             "raise the limit here and in BundledPackFileTest if it is meant")

    TARGET.mkdir(parents=True, exist_ok=True)
    (TARGET / f"{PACK}.pack").write_bytes(data)
    info = {key: entry[key] for key in KEPT if key in entry}
    (TARGET / f"{PACK}.json").write_text(json.dumps(info, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    foods = (entry.get("rowCounts") or {}).get("food", "?")
    print(f"{PACK} {entry['version']}: {len(data)} bytes, {foods} foods, built {entry['builtAt']}")
    print(f"written to {TARGET}")


if __name__ == "__main__":
    main()
