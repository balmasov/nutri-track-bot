#!/usr/bin/env python3
"""Takes the screenshots for Google Play on an emulator, in English and Russian, for phone, 7" and 10" tablet.

    ./gradlew :shared:demoBackup -PdemoLang=en && ./gradlew :shared:demoBackup -PdemoLang=ru
    ./gradlew :androidApp:assembleRehearsal -PAPP_API_BASE_URL=https://<any test server>
    python3 tools/store_screenshots.py --serial emulator-5554

The release-like build is installed under its own application id and cleared for each language; the made-up diary comes in
through "Restore from a backup", as for any user. Needs a running emulator (API 33 or newer) and Pillow.
Only emulators: the script clears the app's data and changes the screen size.
"""
import argparse
import io
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from PIL import Image

APP = "com.nutritrack.app.rehearsal"
HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)

# Size and density of the pictures. Google Play: phone up to 2.3 times as high as wide, tablets 16:9 and 1080 px or more.
DEVICES = {
    "phone": (1080, 2160, 320),
    "tablet7": (1080, 1920, 288),
    "tablet10": (2560, 1440, 288),
}

TEXTS = {
    "en": dict(restore="Restore from a backup", confirm="Restore", diary="Diary", recipes="Recipes", report="Report", more="More",
               add="Add food", kcal="kcal", dish="Buckwheat with chicken", privacy="Privacy", week="Previous week"),
    "ru": dict(restore="Восстановить из копии", confirm="Восстановить", diary="Дневник", recipes="Рецепты", report="Отчёт", more="Ещё",
               add="Добавить еду", kcal="ккал", dish="Гречка с курицей", privacy="Конфиденциальность", week="Предыдущая неделя"),
}


class Emulator:
    def __init__(self, adb, serial):
        if not serial.startswith("emulator-"):
            sys.exit("Only emulators: this clears the app's data and changes the screen.")
        self.base = [adb, "-s", serial]

    def run(self, *args, binary=False):
        out = subprocess.run(self.base + list(args), check=True, capture_output=True).stdout
        return out if binary else out.decode("utf-8", "replace")

    def shell(self, command):
        return self.run("shell", command)

    def nodes(self):
        for _ in range(5):
            dump = self.shell("uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; cat /data/local/tmp/ui.xml")
            try:
                return [(n.get("text") or n.get("content-desc") or "", list(map(int, re.findall(r"\d+", n.get("bounds")))))
                        for n in ET.fromstring(dump).iter("node")]
            except ET.ParseError:
                time.sleep(0.5)
        sys.exit("The screen could not be read.")

    def find(self, text, seconds=20):
        """The centre of the first element with this text; exact matches first."""
        end = time.time() + seconds
        while True:
            nodes = self.nodes()
            for match in (lambda t: t == text, lambda t: t.startswith(text), lambda t: text in t):
                for label, box in nodes:
                    if match(label) and box[2] > box[0]:
                        return (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
            if time.time() > end:
                sys.exit(f'"{text}" is not on the screen. There is: {[label for label, _ in nodes if label]}')
            time.sleep(0.5)

    def tap(self, text):
        x, y = self.find(text)
        self.shell(f"input tap {x} {y}")
        time.sleep(1)

    def back(self):
        self.shell("input keyevent KEYCODE_BACK")
        time.sleep(1)

    def picture(self, path, size):
        image = Image.open(io.BytesIO(self.run("exec-out", "screencap", "-p", binary=True))).convert("RGB")
        if image.size != size:
            sys.exit(f"The picture is {image.size}, not {size}")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        # 256 colours are enough for this interface and make the files a third of the size.
        image.quantize(256, dither=Image.Dither.NONE).convert("RGB").save(path, optimize=True)
        print(os.path.relpath(path, ROOT), os.path.getsize(path) // 1024, "KB")


def quiet_status_bar(emulator):
    """Again after each change of size: the status bar is built anew then and would show its icons twice."""
    emulator.shell("settings put global sysui_demo_allowed 1")
    for extra in ("exit", "enter", "clock -e hhmm 1200", "battery -e level 100 -e plugged false", "notifications -e visible false",
                  "network -e wifi show -e level 4 -e fully true -e mobile hide"):
        emulator.shell(f"am broadcast -a com.android.systemui.demo -e command {extra} >/dev/null")


def start(emulator):
    emulator.shell(f"am force-stop {APP}")
    emulator.shell(f"am start -W -n {APP}/com.nutritrack.app.MainActivity")


def restore(emulator, lang, demo_dir):
    t = TEXTS[lang]
    name = f"nutritrack-demo-{lang}.json"
    emulator.run("push", os.path.join(demo_dir, name), f"/sdcard/Download/{name}")
    emulator.shell(f"pm clear {APP}")
    emulator.shell(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
    emulator.shell(f"cmd locale set-app-locales {APP} --locales {lang}")
    start(emulator)
    emulator.tap(t["restore"])
    emulator.tap(name)
    emulator.tap(t["confirm"])
    emulator.find(t["kcal"])


def take(emulator, lang, device, out):
    t = TEXTS[lang]
    width, height, density = DEVICES[device]
    emulator.shell(f"wm size {width}x{height}")
    emulator.shell(f"wm density {density}")
    time.sleep(2)
    quiet_status_bar(emulator)
    start(emulator)

    def picture(number, name):
        time.sleep(1.5)
        emulator.picture(os.path.join(out, device, f"{lang}-{number}-{name}.png"), (width, height))

    emulator.find(t["dish"])
    picture(1, "diary")
    emulator.tap(t["add"])
    emulator.tap(t["dish"])
    if width > height:
        emulator.back()  # the keyboard would cover the button
    picture(2, "portion")
    start(emulator)
    emulator.tap(t["recipes"])
    emulator.tap(t["dish"])
    picture(3, "recipe")
    start(emulator)
    emulator.tap(t["report"])
    emulator.tap(t["week"])
    emulator.find(t["kcal"])
    picture(4, "report")
    start(emulator)
    emulator.tap(t["more"])
    emulator.tap(t["privacy"])
    picture(5, "privacy")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default=os.path.join(os.environ.get("ANDROID_HOME", ""), "platform-tools", "adb"))
    parser.add_argument("--apk", default=os.path.join(ROOT, "androidApp/build/outputs/apk/rehearsal/androidApp-rehearsal.apk"))
    parser.add_argument("--demo", default=os.path.join(ROOT, "shared/build/demo"))
    parser.add_argument("--out", default=os.path.join(ROOT, "docs/release/screenshots"))
    parser.add_argument("--langs", default="en,ru")
    parser.add_argument("--devices", default=",".join(DEVICES))
    args = parser.parse_args()
    emulator = Emulator(args.adb, args.serial)
    print(emulator.run("install", "-r", args.apk).strip())
    try:
        for lang in args.langs.split(","):
            restore(emulator, lang, args.demo)
            for device in args.devices.split(","):
                take(emulator, lang, device, args.out)
            emulator.shell("wm size reset")
            emulator.shell("wm density reset")
    finally:
        emulator.shell("wm size reset")
        emulator.shell("wm density reset")
        emulator.shell("am broadcast -a com.android.systemui.demo -e command exit >/dev/null")
        emulator.shell("settings delete global sysui_demo_allowed")
        for lang in args.langs.split(","):
            emulator.shell(f"rm -f /sdcard/Download/nutritrack-demo-{lang}.json")


if __name__ == "__main__":
    main()
