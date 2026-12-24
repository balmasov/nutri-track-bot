#!/usr/bin/env python3
"""What a release APK of the app must and must not contain (README "Release build").

    python3 tools/check_release.py <release.apk> --url https://api.example.com
    python3 tools/check_release.py <debug.apk> --must-fail     # the checks do find what they look for

Reads the APK itself: the merged manifest and the network rules (aapt2 of the Android SDK), the class names and texts
of the dex files, the packaged resources and the native libraries. Exit code 1 when something is wrong. Python 3.9+,
no packages; needs ANDROID_HOME.
"""
import argparse
import hashlib
import json
import os
import re
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

APP_ID = "com.nutritrack.app"

# Every permission of the app with its reason; a new one (also one that a library brings) must be added here.
PERMISSIONS = {
    "android.permission.INTERNET",  # our server
    "android.permission.CAMERA",  # the barcode scanner
    "android.permission.POST_NOTIFICATIONS",  # meal reminders
    "android.permission.RECEIVE_BOOT_COMPLETED",  # reminders after a restart of the phone; WorkManager
    "android.permission.ACCESS_NETWORK_STATE",  # WorkManager: "Wi-Fi only" downloads
    "android.permission.WAKE_LOCK",  # WorkManager
    "android.permission.FOREGROUND_SERVICE",  # WorkManager
    f"{APP_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",  # AndroidX: keeps the app's own receivers private
}

# What other apps can start. Those of the libraries are guarded by a system permission.
EXPORTED = {
    f"{APP_ID}.MainActivity",
    "androidx.work.impl.background.systemjob.SystemJobService",
    "androidx.work.impl.diagnostics.DiagnosticsReceiver",
    "androidx.profileinstaller.ProfileInstallReceiver",
}

# Class names (as in the dex) that only a debug or a test build has.
FORBIDDEN_CLASSES = [
    (r"Lcom/nutritrack/app/ui/text/(PadTexts|PseudoLength)[;$]", "the \"Pad texts\" debug setting"),
    (r"Landroidx/compose/ui/tooling/(?!preview/)", "Compose's preview tooling"),
    (r"Lio/ktor/client/engine/mock/", "Ktor's mock server"),
    (r"L(org/junit|kotlin/test|kotlinx/coroutines/test|org/robolectric|androidx/test|androidx/compose/ui/test)/", "test code"),
]
FORBIDDEN_TEXTS = [
    (r"10\.0\.2\.2", "the debug default of APP_API_BASE_URL"),
    (r"^(debug_tools|pad_texts|Pad texts)$", "the \"Pad texts\" debug setting"),
]
PAGE = 16 * 1024


def aapt2():
    tools = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or "") / "build-tools"
    found = sorted((p for p in tools.glob("*/aapt2*") if p.is_file()), key=lambda p: [int(n) for n in re.findall(r"\d+", p.parent.name)])
    if not found:
        sys.exit(f"No aapt2 under {tools}: set ANDROID_HOME")
    return str(found[-1])


def dump(apk, *args):
    return subprocess.run([aapt2(), "dump", *args, str(apk)], check=True, capture_output=True, encoding="utf-8").stdout


def dex_texts(data):
    """All strings of a dex file: class names, texts of the code, member names."""
    count, offset = struct.unpack_from("<II", data, 56)
    for i in range(count):
        at = struct.unpack_from("<I", data, offset + 4 * i)[0]
        while data[at] & 0x80:  # the length, not needed
            at += 1
        yield data[at + 1:data.index(b"\0", at + 1)].decode("utf-8", "replace")


def dex_classes(data):
    """The classes a dex file defines (not those it only mentions)."""
    texts = list(dex_texts(data))
    types = struct.unpack_from("<I", data, 68)[0]
    count, offset = struct.unpack_from("<II", data, 96)
    for i in range(count):
        kind = struct.unpack_from("<I", data, offset + 32 * i)[0]
        yield texts[struct.unpack_from("<I", data, types + 4 * kind)[0]]


def elements(tree):
    """(name, attributes) of every element of an `aapt2 dump xmltree`."""
    current = None
    for line in tree.splitlines():
        element = re.match(r"\s*E: (\S+)", line)
        attribute = re.match(r"\s*A: (?:\S+:)?([\w-]+)(?:\(0x[0-9a-f]+\))?=(.*)", line)
        if element:
            if current:
                yield current
            current = (element.group(1), {})
        elif attribute and current:
            value = attribute.group(2)
            text = re.match(r'"(.*?)"', value)
            current[1][attribute.group(1)] = text.group(1) if text else value.split(" ")[0]
    if current:
        yield current


def check(apk, url, version):
    problems = []
    facts = []
    manifest = list(elements(dump(apk, "xmltree", "--file", "AndroidManifest.xml")))
    root = next(a for name, a in manifest if name == "manifest")
    app = next(a for name, a in manifest if name == "application")
    sdk = next(a for name, a in manifest if name == "uses-sdk")

    # --- manifest
    if root.get("package") != APP_ID:
        problems.append(f"application id is {root.get('package')}, not {APP_ID}")
    if (root.get("versionCode"), root.get("versionName")) != (version["versionCode"], version["versionName"]):
        problems.append(f"version {root.get('versionCode')} ({root.get('versionName')}) is not version.properties'")
    facts.append(f"{root.get('package')} {root.get('versionName')} ({root.get('versionCode')}), target SDK {sdk.get('targetSdkVersion')}")
    if app.get("debuggable") == "true":
        problems.append("debuggable")
    if "icon" not in app:
        problems.append("no icon")
    if app.get("testOnly") == "true":
        problems.append("testOnly")
    if app.get("usesCleartextTraffic") == "true":
        problems.append("usesCleartextTraffic is on")
    permissions = {a.get("name") for name, a in manifest if name.startswith("uses-permission")}
    if permissions - PERMISSIONS:
        problems.append(f"permissions that are not on the list: {sorted(permissions - PERMISSIONS)}")
    exported = {a.get("name") for name, a in manifest
                if name in ("activity", "activity-alias", "service", "receiver", "provider") and a.get("exported") == "true"}
    if exported - EXPORTED:
        problems.append(f"exported components that are not on the list: {sorted(exported - EXPORTED)}")
    facts.append(f"{len(permissions)} permissions, {len(exported)} exported components")

    # --- network rules: HTTPS only, the system's certificate authorities only
    rules = re.search(r"xml/network_security_config\n\s*\(\) \(file\) (\S+)", dump(apk, "resources"))
    if not rules or "networkSecurityConfig" not in app:
        problems.append("no network security config")
    else:
        config = list(elements(dump(apk, "xmltree", "--file", rules.group(1))))
        if any(a.get("cleartextTrafficPermitted") == "true" for _, a in config):
            problems.append("plain HTTP is allowed")
        if [a.get("cleartextTrafficPermitted") for name, a in config if name == "base-config"] != ["false"]:
            problems.append("plain HTTP is not refused")
        if [a.get("src") for name, a in config if name == "certificates"] != ["system"]:
            problems.append("trusts more than the system's certificate authorities")

    with zipfile.ZipFile(apk) as z:
        names = z.namelist()
        # --- code
        dex = [z.read(n) for n in names if re.fullmatch(r"classes\d*\.dex", n)]
        classes = [c for d in dex for c in dex_classes(d)]
        texts = {t for d in dex for t in dex_texts(d)}
        facts.append(f"{len(classes)} classes in {len(dex)} dex files")
        if not any(c.startswith("Lcom/nutritrack/app/") for c in classes):
            problems.append("no class of the app found: this check looks at the wrong names")
        for pattern, what in FORBIDDEN_CLASSES:
            hits = [c for c in classes if re.match(pattern, c)]
            if hits:
                problems.append(f"{what}: {hits[0]} ({len(hits)} classes)")
        for pattern, what in FORBIDDEN_TEXTS:
            hits = [t for t in texts if re.search(pattern, t)]
            if hits:
                problems.append(f"{what}: the text {hits[0]!r}")
        if url and url not in texts:
            problems.append(f"the server address {url} is not in the code")
        # --- resources
        for n in names:
            if n.startswith("assets/composeResources/") and n.endswith(".cvr") and b"pad_texts" in z.read(n):
                problems.append(f"\"Pad texts\" in {n}")
        # --- the basic food pack inside the app: there, and the bytes of the repository (a build step that "helps"
        # with a .gz asset, for example, would unpack it, and the app would refuse the file at its first start)
        packs = "assets/composeResources/com.nutritrack.app.resources/files/packs/"
        others = sorted(n[len(packs):] for n in names if n.startswith(packs) and n[len(packs):] not in ("generic.json", "generic.pack"))
        if packs + "generic.json" not in names or packs + "generic.pack" not in names:
            problems.append("the basic food pack is not in the APK (generic.json and generic.pack)")
        elif others:
            # A second copy costs megabytes and nobody sees it: a file left over from an earlier build, for example.
            problems.append(f"more than the basic food pack in the APK's pack folder: {', '.join(others)}")
        else:
            info = json.loads(z.read(packs + "generic.json"))
            pack = z.read(packs + "generic.pack")
            if len(pack) != info["size"] or hashlib.sha256(pack).hexdigest() != info["sha256"].lower():
                problems.append("the basic food pack in the APK is not the file its description names")
            else:
                facts.append(f"basic food pack {info['version']}, {len(pack) / 1e6:.1f} MB")
        # --- native libraries: Google Play wants 64-bit code that loads with 16 KB memory pages
        libraries = [n for n in names if n.startswith("lib/")]
        abis = {n.split("/")[1] for n in libraries}
        if abis != {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}:
            problems.append(f"native libraries for {sorted(abis)}")
        for n in libraries:
            if n.split("/")[1] not in ("arm64-v8a", "x86_64"):
                continue
            elf = z.read(n)
            start = struct.unpack_from("<Q", elf, 32)[0]
            size, count = struct.unpack_from("<HH", elf, 54)
            headers = [start + i * size for i in range(count)]
            if any(struct.unpack_from("<I", elf, h)[0] == 1 and struct.unpack_from("<Q", elf, h + 48)[0] < PAGE for h in headers):
                problems.append(f"{n} does not load with 16 KB pages")
    facts.append(f"{Path(apk).stat().st_size / 1e6:.1f} MB")
    return problems, facts


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("apk")
    parser.add_argument("--url", help="the APP_API_BASE_URL of the build")
    parser.add_argument("--must-fail", action="store_true", help="a debug APK: succeed only if its debug parts are found")
    args = parser.parse_args()
    lines = (Path(__file__).parent.parent / "version.properties").read_text(encoding="utf-8").splitlines()
    version = dict(line.split("=", 1) for line in lines if "=" in line and not line.startswith("#"))
    problems, facts = check(args.apk, args.url, version)
    print("\n".join(facts))
    print("\n".join(f"PROBLEM: {p}" for p in problems) or "OK: nothing of a debug build found")
    if args.must_fail:
        expected = ["debuggable", "plain HTTP is allowed", "trusts more", "Pad texts", "preview tooling", "APP_API_BASE_URL"]
        missed = [e for e in expected if not any(e in p for p in problems)]
        print(f"The check misses in a debug build: {missed}" if missed else "OK: the check finds what a debug build has")
        sys.exit(1 if missed else 0)
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
