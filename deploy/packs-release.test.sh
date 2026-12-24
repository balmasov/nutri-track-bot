#!/usr/bin/env bash
# Tests of packs-release.sh with a stand-in for gh that keeps "releases" as directories. Needs bash, jq, sha256sum
# and GNU date; run it with `bash deploy/packs-release.test.sh` (the Packs workflow does on every pull request).
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
root=$(mktemp -d)
trap 'rm -rf "$root"' EXIT
export FAKE_GH_DIR="$root/releases"
mkdir -p "$FAKE_GH_DIR" "$root/bin"

# ---- the stand-in for gh: only what packs-release.sh calls ----------------------------------------------------
cat > "$root/bin/gh" <<'GH'
#!/usr/bin/env bash
set -euo pipefail
[ "$1" = release ] || { echo "fake gh: only 'release' is known" >&2; exit 2; }
command=$2
shift 2
echo "gh release $command $*" >> "$FAKE_GH_DIR/../calls.log"
case "$command" in
    view)
        tag=$1
        [ -d "$FAKE_GH_DIR/$tag" ] || { echo "release not found" >&2; exit 1; }
        if [[ " $* " == *" assets "* ]]; then ls "$FAKE_GH_DIR/$tag"; fi
        ;;
    list)
        ls "$FAKE_GH_DIR" | grep -E '^packs-[0-9]{4}-[0-9]{2}-[0-9]{2}$' || true
        ;;
    create|upload)
        tag=$1
        shift
        if [ "$command" = create ]; then
            [ -d "$FAKE_GH_DIR/$tag" ] && { echo "release exists" >&2; exit 1; }
            mkdir -p "$FAKE_GH_DIR/$tag"
        else
            [ -d "$FAKE_GH_DIR/$tag" ] || { echo "release not found" >&2; exit 1; }
        fi
        clobber=no
        files=()
        while [ $# -gt 0 ]; do
            case "$1" in
                --title|--notes|--target) shift ;;
                --clobber) clobber=yes ;;
                --latest=false) ;;
                -*) echo "fake gh: unknown option $1" >&2; exit 2 ;;
                *) files+=("$1") ;;
            esac
            shift
        done
        for file in "${files[@]}"; do
            name=$(basename "$file")
            if [ -e "$FAKE_GH_DIR/$tag/$name" ] && [ "$clobber" = no ]; then echo "asset exists: $name" >&2; exit 1; fi
            cp "$file" "$FAKE_GH_DIR/$tag/$name"
        done
        ;;
    download)
        tag=$1
        shift
        [ -d "$FAKE_GH_DIR/$tag" ] || { echo "release not found" >&2; exit 1; }
        dir=.
        patterns=()
        while [ $# -gt 0 ]; do
            case "$1" in
                --dir) dir=$2; shift ;;
                --pattern) patterns+=("$2"); shift ;;
                *) echo "fake gh: unknown option $1" >&2; exit 2 ;;
            esac
            shift
        done
        mkdir -p "$dir"
        found=no
        for asset in "$FAKE_GH_DIR/$tag"/*; do
            [ -e "$asset" ] || continue
            for pattern in "${patterns[@]}"; do
                # shellcheck disable=SC2053
                if [[ $(basename "$asset") == $pattern ]]; then cp "$asset" "$dir/"; found=yes; fi
            done
        done
        [ "$found" = yes ] || { echo "no assets match the file pattern" >&2; exit 1; }
        ;;
    delete-asset)
        rm "$FAKE_GH_DIR/$1/$2"
        ;;
    delete)
        [[ " $* " == *" --cleanup-tag "* ]] || { echo "fake gh: a release is deleted with its tag" >&2; exit 2; }
        rm -r "${FAKE_GH_DIR:?}/$1"
        ;;
    *) echo "fake gh: unknown command release $command" >&2; exit 2 ;;
esac
GH
chmod +x "$root/bin/gh"
export PATH="$root/bin:$PATH"

# ---- helpers --------------------------------------------------------------------------------------------------
failures=0
check() { # check <what> <command...>
    local what=$1
    shift
    if "$@"; then echo "  ok   $what"; else echo "  FAIL $what"; failures=$((failures + 1)); fi
}
assets() { ls "$FAKE_GH_DIR/$1" | tr '\n' ' ' | sed 's/ $//'; }
same() { [ "$1" = "$2" ] || { echo "       expected: $2"; echo "       actual:   $1"; return 1; }; }
encode() { base64 -w0 | tr '+/' '-_' | tr -d '='; }

# A packs directory as the server leaves it: <name>/<version>.sqlite.gz and manifest.json with the signed copy.
# make_packs <dir> <name>=<version>...   (the "signature" is only a text here: publishing does not check it)
make_packs() {
    local dir=$1 entries=() spec name version file sha
    shift
    for spec in "$@"; do
        name=${spec%%=*}
        version=${spec#*=}
        file="$dir/$name/$version.sqlite.gz"
        if [ ! -f "$file" ]; then mkdir -p "$dir/$name"; echo "$name $version" > "$file"; fi
        sha=$(sha256sum "$file" | cut -d' ' -f1)
        entries+=("$(jq -nc --arg n "$name" --arg v "$version" --arg s "$sha" '{name: $n, version: $v, sha256: $s}')")
    done
    local packs content
    packs=$(printf '%s\n' "${entries[@]}" | jq -sc .)
    content=$(jq -nc --argjson p "$packs" '{format: 1, generatedAt: "2026-12-27T05:00:00Z", packs: $p}')
    jq -n --argjson p "$packs" --arg m "$(printf '%s' "$content" | encode)" \
        '{generatedAt: "2026-12-27T05:00:00Z", packs: $p, retained: [{name: "generic", version: "old"}],
          signed: {manifest: $m, signature: "c2lnbmF0dXJl"}}' > "$dir/manifest.json"
}

# ---- the tests ------------------------------------------------------------------------------------------------
echo "restore without a release"
mkdir "$root/empty"
check "does nothing and succeeds" bash "$here/packs-release.sh" restore "$root/empty"
check "leaves the directory empty" same "$(ls "$root/empty")" ""

echo "first publish"
week1="$root/week1"
make_packs "$week1" generic=2026-12-27.1 branded=2026-12-27.1 off_us=2026-12-27.1
PACKS_DATE=2026-12-27 bash "$here/packs-release.sh" publish "$week1" > "$root/out" || { cat "$root/out"; failures=$((failures + 1)); }
expected="branded-2026-12-27.1.sqlite.gz generic-2026-12-27.1.sqlite.gz manifest.json manifest.signed.json off_us-2026-12-27.1.sqlite.gz"
check "packs-latest has the three packs and both manifests" same "$(assets packs-latest)" "$expected"
check "the dated release has the packs and the signed manifest" same "$(assets packs-2026-12-27)" \
    "branded-2026-12-27.1.sqlite.gz generic-2026-12-27.1.sqlite.gz manifest.signed.json off_us-2026-12-27.1.sqlite.gz"
check "manifest.signed.json is the signed object of the manifest" same \
    "$(jq -c . "$FAKE_GH_DIR/packs-latest/manifest.signed.json")" "$(jq -c .signed "$week1/manifest.json")"
check "the asset is the pack file" cmp -s "$FAKE_GH_DIR/packs-latest/generic-2026-12-27.1.sqlite.gz" "$week1/generic/2026-12-27.1.sqlite.gz"
check "the files went up before the manifest" same \
    "$(grep -n -E 'upload packs-latest' "$root/calls.log" | head -1 | grep -c 'sqlite.gz')" "1"

echo "restore before the next refresh"
week2="$root/week2"
check "succeeds" bash "$here/packs-release.sh" restore "$week2"
check "the files are back in the server's layout" same "$(cd "$week2" && ls -- */* | tr '\n' ' ' | sed 's/ $//')" \
    "branded/2026-12-27.1.sqlite.gz generic/2026-12-27.1.sqlite.gz off_us/2026-12-27.1.sqlite.gz"
check "the manifest names them and promises no earlier version" same \
    "$(jq -c '[(.packs | length), (.retained | length)]' "$week2/manifest.json")" "[3,0]"
check "a second restore into the same directory is refused" bash -c "! bash '$here/packs-release.sh' restore '$week2' 2>/dev/null"

echo "second publish: one pack changed"
make_packs "$week2" generic=2027-01-03.1 branded=2026-12-27.1 off_us=2026-12-27.1
PACKS_DATE=2027-01-03 bash "$here/packs-release.sh" publish "$week2" > "$root/out" || { cat "$root/out"; failures=$((failures + 1)); }
check "packs-latest keeps the file of the manifest before, for downloads that have started" same "$(assets packs-latest)" \
    "branded-2026-12-27.1.sqlite.gz generic-2026-12-27.1.sqlite.gz generic-2027-01-03.1.sqlite.gz manifest.json manifest.signed.json off_us-2026-12-27.1.sqlite.gz"
check "both dated releases are there" same "$(ls "$FAKE_GH_DIR" | tr '\n' ' ' | sed 's/ $//')" "packs-2026-12-27 packs-2027-01-03 packs-latest"

echo "third publish, five weeks later"
make_packs "$week2" generic=2027-01-31.1 branded=2026-12-27.1 off_us=2026-12-27.1
PACKS_DATE=2027-01-31 bash "$here/packs-release.sh" publish "$week2" > "$root/out" || { cat "$root/out"; failures=$((failures + 1)); }
check "the oldest version is gone from packs-latest" same "$(assets packs-latest)" \
    "branded-2026-12-27.1.sqlite.gz generic-2027-01-03.1.sqlite.gz generic-2027-01-31.1.sqlite.gz manifest.json manifest.signed.json off_us-2026-12-27.1.sqlite.gz"
check "dated releases older than 28 days are deleted, the one of exactly 28 days stays" same \
    "$(ls "$FAKE_GH_DIR" | tr '\n' ' ' | sed 's/ $//')" "packs-2027-01-03 packs-2027-01-31 packs-latest"

echo "the same day again"
PACKS_DATE=2027-01-31 bash "$here/packs-release.sh" publish "$week2" > "$root/out" || { cat "$root/out"; failures=$((failures + 1)); }
check "a second run on one day replaces the files of that day" same "$(assets packs-2027-01-31)" \
    "branded-2026-12-27.1.sqlite.gz generic-2027-01-31.1.sqlite.gz manifest.signed.json off_us-2026-12-27.1.sqlite.gz"

echo "what must not be published"
before=$(assets packs-latest)
jq 'del(.signed)' "$week2/manifest.json" > "$root/unsigned.json"
mkdir "$root/unsigned" && cp -r "$week2"/* "$root/unsigned/" && cp "$root/unsigned.json" "$root/unsigned/manifest.json"
check "an unsigned manifest is refused" bash -c "! PACKS_DATE=2027-02-07 bash '$here/packs-release.sh' publish '$root/unsigned' 2>/dev/null"
mkdir "$root/damaged" && cp -r "$week2"/* "$root/damaged/" && echo "other bytes" > "$root/damaged/branded/2026-12-27.1.sqlite.gz"
check "a file that is not the one of the manifest is refused" bash -c "! PACKS_DATE=2027-02-07 bash '$here/packs-release.sh' publish '$root/damaged' 2>/dev/null"
mkdir "$root/missing" && cp -r "$week2"/* "$root/missing/" && rm "$root/missing/off_us/2026-12-27.1.sqlite.gz"
check "a missing file is refused" bash -c "! PACKS_DATE=2027-02-07 bash '$here/packs-release.sh' publish '$root/missing' 2>/dev/null"
check "nothing changed in packs-latest" same "$(assets packs-latest)" "$before"
check "no release was made for that day" bash -c "[ ! -e '$FAKE_GH_DIR/packs-2027-02-07' ]"

echo "restore when the release is damaged"
echo "not the pack" > "$FAKE_GH_DIR/packs-latest/off_us-2026-12-27.1.sqlite.gz"
check "succeeds" bash "$here/packs-release.sh" restore "$root/week3"
check "the damaged pack is left out, to be built new" same "$(cd "$root/week3" && ls -- */* | tr '\n' ' ' | sed 's/ $//')" \
    "branded/2026-12-27.1.sqlite.gz generic/2027-01-31.1.sqlite.gz"

echo
if [ "$failures" -gt 0 ]; then
    echo "$failures check(s) failed"
    exit 1
fi
echo "all checks passed"
