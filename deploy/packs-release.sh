#!/usr/bin/env bash
# The app's offline packs as assets of GitHub releases: a second place to download them from when our server is
# down. Run by .github/workflows/packs.yml around a data refresh; needs gh (with GH_TOKEN and GH_REPO), jq, sha256sum.
#
#   packs-release.sh restore <packs-dir>   before the refresh: put the packs of the release "packs-latest" back into
#                                          an empty packs directory, so a pack whose content did not change keeps
#                                          its version and the phones download nothing
#   packs-release.sh publish <packs-dir>   after the refresh: upload the packs and the signed manifest
#
# Releases:
#   packs-latest        the one the app asks: manifest.signed.json and <name>-<version>.sqlite.gz for every pack
#                       of it, plus the files of the manifest before it, so a download that has started can finish
#   packs-YYYY-MM-DD    the same files under the date of the run, deleted after PACKS_KEEP_DAYS (28) days
#
# The app takes a file only when the manifest's signature is valid and the file has the SHA-256 the manifest
# names (docs/deploy/pack-signing.md), so nothing here has to be trusted; it only has to be there.
set -euo pipefail

LATEST=packs-latest
SIGNED=manifest.signed.json
INTERNAL=manifest.json
KEEP_DAYS=${PACKS_KEEP_DAYS:-28}
TODAY=${PACKS_DATE:-$(date -u +%F)}

fail() {
    echo "packs-release: $*" >&2
    exit 1
}

# base64url without padding -> bytes
decode() {
    local text
    text=$(tr '_-' '/+')
    case $((${#text} % 4)) in
        2) text+='==' ;;
        3) text+='=' ;;
    esac
    printf '%s' "$text" | base64 -d
}

# The packs of a signed manifest file as lines of: name <tab> version <tab> sha256
packs_of() {
    jq -r '.manifest' "$1" | decode | jq -r '.packs[] | [.name, .version, .sha256] | @tsv'
}

asset_name() {
    echo "$1-$2.sqlite.gz"
}

release_exists() {
    gh release view "$1" --json tagName >/dev/null 2>&1
}

restore() {
    local dir=$1 work
    mkdir -p "$dir"
    [ -e "$dir/$INTERNAL" ] && fail "$dir already has a manifest: restore is for an empty packs directory"
    if ! release_exists "$LATEST"; then
        echo "packs-release: no release $LATEST yet, every pack will be built new"
        return 0
    fi
    work=$(mktemp -d)
    # The whole restore is an optimisation: whatever is missing or damaged only means that a pack gets a new version.
    if ! gh release download "$LATEST" --dir "$work" --pattern "$INTERNAL" --pattern "$SIGNED" --pattern '*.sqlite.gz'; then
        echo "packs-release: $LATEST could not be downloaded, every pack will be built new"
        rm -rf "$work"
        return 0
    fi
    if [ ! -s "$work/$INTERNAL" ] || ! jq -e '.packs | type == "array"' "$work/$INTERNAL" >/dev/null 2>&1; then
        echo "packs-release: $LATEST has no usable $INTERNAL, every pack will be built new"
        rm -rf "$work"
        return 0
    fi
    local name version sha file
    while IFS=$'\t' read -r name version sha; do
        file="$work/$(asset_name "$name" "$version")"
        if [ -f "$file" ] && echo "$sha  $file" | sha256sum --check --status; then
            mkdir -p "$dir/$name"
            mv "$file" "$dir/$name/$version.sqlite.gz"
            echo "packs-release: restored $name $version"
        else
            echo "packs-release: $name $version is not in $LATEST as the manifest describes it; it will be built new"
        fi
    done < <(jq -r '.packs[] | [.name, .version, .sha256] | @tsv' "$work/$INTERNAL")
    # Earlier versions are not restored; the manifest must not promise files that are not there.
    jq '.retained = []' "$work/$INTERNAL" > "$dir/$INTERNAL"
    rm -rf "$work"
}

publish() {
    local dir=$1 work
    [ -s "$dir/$INTERNAL" ] || fail "$dir has no manifest: the refresh built nothing"
    jq -e '(.signed.manifest | type == "string") and (.signed.signature | type == "string")' "$dir/$INTERNAL" >/dev/null \
        || fail "the manifest is not signed (PACK_SIGNING_KEY): nothing is published, the app would take none of it"
    work=$(mktemp -d)
    jq '.signed' "$dir/$INTERNAL" > "$work/$SIGNED"

    local name version sha file count=0
    local -a files=()
    local -A keep=()
    while IFS=$'\t' read -r name version sha; do
        file="$work/$(asset_name "$name" "$version")"
        [ -f "$dir/$name/$version.sqlite.gz" ] || fail "$name $version is in the manifest but its file is missing"
        cp "$dir/$name/$version.sqlite.gz" "$file"
        echo "$sha  $file" | sha256sum --check --status || fail "$name $version does not have the SHA-256 of the manifest"
        files+=("$file")
        keep[$(basename "$file")]=1
        count=$((count + 1))
    done < <(packs_of "$work/$SIGNED")
    [ "$count" -gt 0 ] || fail "the signed manifest names no pack"
    keep[$SIGNED]=1
    keep[$INTERNAL]=1
    cp "$dir/$INTERNAL" "$work/$INTERNAL"

    local notes="Offline food databases of the NutriTrack app, rebuilt every week from USDA FoodData Central (CC0) and \
Open Food Facts (ODbL: https://opendatacommons.org/licenses/odbl/1-0/, (c) Open Food Facts contributors). The app \
downloads them from here when its own server cannot be reached, and checks the signature of the manifest and the \
SHA-256 of every file. Not an app release."

    # The rolling release: files first, then the manifest that names them. The files of the manifest before stay,
    # so a phone that is in the middle of one can finish it.
    if release_exists "$LATEST"; then
        if gh release download "$LATEST" --dir "$work/previous" --pattern "$SIGNED" 2>/dev/null; then
            while IFS=$'\t' read -r name version sha; do
                keep[$(asset_name "$name" "$version")]=1
            done < <(packs_of "$work/previous/$SIGNED" 2>/dev/null || true)
        fi
    else
        gh release create "$LATEST" --title "Food packs (latest)" --notes "$notes" --latest=false ${PACKS_TARGET:+--target "$PACKS_TARGET"}
    fi
    gh release upload "$LATEST" "${files[@]}" --clobber
    gh release upload "$LATEST" "$work/$INTERNAL" "$work/$SIGNED" --clobber
    local asset
    while IFS= read -r asset; do
        if [ -n "$asset" ] && [ -z "${keep[$asset]:-}" ]; then
            gh release delete-asset "$LATEST" "$asset" --yes
            echo "packs-release: removed $asset from $LATEST"
        fi
    done < <(gh release view "$LATEST" --json assets --jq '.assets[].name')

    # The dated copy.
    local dated="packs-$TODAY"
    if release_exists "$dated"; then
        gh release upload "$dated" "${files[@]}" "$work/$SIGNED" --clobber
    else
        gh release create "$dated" "${files[@]}" "$work/$SIGNED" --title "Food packs $TODAY" --notes "$notes" --latest=false \
            ${PACKS_TARGET:+--target "$PACKS_TARGET"}
    fi

    # Dated copies older than KEEP_DAYS go, with their tags.
    local cutoff tag
    cutoff=$(date -u -d "$TODAY - $KEEP_DAYS days" +%F)
    while IFS= read -r tag; do
        if [ -n "$tag" ] && [[ "${tag#packs-}" < "$cutoff" ]]; then
            gh release delete "$tag" --cleanup-tag --yes
            echo "packs-release: deleted $tag (older than $KEEP_DAYS days)"
        fi
    done < <(gh release list --limit 200 --json tagName --jq '.[].tagName | select(test("^packs-[0-9]{4}-[0-9]{2}-[0-9]{2}$"))')

    rm -rf "$work"
    echo "packs-release: published $count packs to $LATEST and $dated"
}

case "${1:-}" in
    restore) restore "${2:?packs directory}" ;;
    publish) publish "${2:?packs directory}" ;;
    *) fail "usage: packs-release.sh restore|publish <packs-dir>" ;;
esac
