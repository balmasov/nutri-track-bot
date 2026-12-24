#!/usr/bin/env python3
"""A stand-in for the GitHub release the app downloads packs from when our server cannot be reached.

    python3 tools/pack_mirror.py --packs-dir <APP_PACKS_DIR of a server> [--port 8090]
    python3 tools/pack_mirror.py <folder with the assets of a release> [--port 8090]

Serves packs at /packs-latest/ the way GitHub serves release assets: the first address answers with a redirect to
a one-time address (here: the same host, /packs-latest/store/<token>/<file>), which sends the file and understands
`Range`. Build a debug app against it with

    ./gradlew :androidApp:installDebug -PPACK_MIRROR_URL=http://10.0.2.2:8090/packs-latest

(10.0.2.2 is this machine as the emulator sees it), then stop the server the app talks to and start a download in
Food databases.

The first form takes a server's pack folder (`manifest.json` with its `signed` part, `<name>/<version>.sqlite.gz`)
and serves it under the names of a release, as `deploy/packs-release.sh` uploads them: `manifest.signed.json` and
`<name>-<version>.sqlite.gz`. The second form takes a folder that has those files already (downloaded from a real
release, for example). The list must be signed with a key the app accepts; nothing here signs anything.

Every request is printed with its headers, so that one can see what the app sends to another host. For tests on a
developer's machine only: plain HTTP, one request at a time. Python 3.9+, no packages.
"""
import argparse
import base64
import json
import re
import secrets
import sys
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

PREFIX = "/packs-latest/"
NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]*")


def release_of(packs_dir):
    """The assets of a release for a server's pack folder: name -> bytes (the signed list) or Path (a pack file)."""
    signed = json.loads((packs_dir / "manifest.json").read_text(encoding="utf-8")).get("signed")
    if not signed:
        sys.exit(f"error: the manifest of {packs_dir} is not signed: the server needs APP_PACKS_SIGNING_KEY, or run --sign-packs")
    text = signed["manifest"]
    listed = json.loads(base64.urlsafe_b64decode(text + "=" * (-len(text) % 4)))
    files = {"manifest.signed.json": json.dumps(signed).encode()}
    for pack in listed["packs"]:
        files[f"{pack['name']}-{pack['version']}.sqlite.gz"] = packs_dir / pack["name"] / f"{pack['version']}.sqlite.gz"
    return files


class Mirror(BaseHTTPRequestHandler):
    files = {}
    tokens = set()
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def do_GET(self):
        path = self.path.split("?", 1)[0]
        shown = {k: v for k, v in self.headers.items()}
        print(f"GET {self.path}  {shown}", flush=True)
        if not path.startswith(PREFIX):
            return self.answer(404)
        rest = path[len(PREFIX):]
        stored = re.fullmatch(r"store/([0-9a-f]+)/(.+)", rest)
        name = stored.group(2) if stored else rest
        file = self.files.get(name)
        if not NAME.fullmatch(name) or file is None:
            return self.answer(404)
        if not stored:
            token = secrets.token_hex(8)
            self.tokens.add(token)
            return self.answer(302, location=f"{PREFIX}store/{token}/{name}")
        if stored.group(1) not in self.tokens:
            return self.answer(403)
        data = file if isinstance(file, bytes) else file.read_bytes()
        start = 0
        wanted = re.fullmatch(r"bytes=(\d+)-", self.headers.get("Range", ""))
        if wanted:
            start = int(wanted.group(1))
            if start >= len(data):
                return self.answer(416, extra={"Content-Range": f"bytes */{len(data)}"})
        extra = {"Content-Range": f"bytes {start}-{len(data) - 1}/{len(data)}"} if wanted else {}
        self.answer(206 if wanted else 200, body=data[start:], extra=extra)

    def answer(self, status, body=b"", location=None, extra=None):
        self.send_response(status)
        if location:
            self.send_header("Location", location)
        for key, value in (extra or {}).items():
            self.send_header(key, value)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except (BrokenPipeError, ConnectionResetError):
            print("  the app closed the connection", flush=True)
        print(f"  -> {status}" + (f" {location}" if location else f", {len(body)} bytes"), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("folder", type=Path, nargs="?", help="a folder with the assets of a release")
    parser.add_argument("--packs-dir", type=Path, help="the pack folder of a server (APP_PACKS_DIR)")
    parser.add_argument("--port", type=int, default=8090)
    args = parser.parse_args()
    if (args.folder is None) == (args.packs_dir is None):
        parser.error("give a release folder or --packs-dir")
    if args.packs_dir:
        Mirror.files = release_of(args.packs_dir)
    else:
        Mirror.files = {p.name: p for p in args.folder.iterdir() if p.is_file()}
        if "manifest.signed.json" not in Mirror.files:
            sys.exit(f"error: {args.folder} has no manifest.signed.json")
    missing = [name for name, file in Mirror.files.items() if isinstance(file, Path) and not file.is_file()]
    if missing:
        sys.exit(f"error: listed and not there: {', '.join(missing)}")
    names = sorted(Mirror.files)
    print(f"serving {len(names)} files at http://0.0.0.0:{args.port}{PREFIX}: {', '.join(names)}", flush=True)
    HTTPServer(("0.0.0.0", args.port), Mirror).serve_forever()


if __name__ == "__main__":
    main()
