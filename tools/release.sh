#!/usr/bin/env bash
# Publishes a PenLab update that the in-app "Check for updates" finds (app/.../update/Updates.kt).
#
#   tools/release.sh "What changed, one line per item"
#
# 1. Builds the universal release APK (needs the shared key in ~/.config/penlab/keystore.properties,
#    or every user's update would be refused as "signed differently").
# 2. Checks the signer is CN=PenLab and that the working tree is clean (the version comes from git).
# 3. Creates GitHub release v1.0.<versionCode> on penlab-app/penlab with the APK attached.
# The release is PUBLIC (the repo is). Plugin APKs are never attached here.
set -euo pipefail
cd "$(dirname "$0")/.."
notes="${1:?usage: tools/release.sh \"release notes\"}"
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "Commit first: the version comes from git." >&2; exit 1; }
code=$(git rev-list --count HEAD); hash=$(git rev-parse --short HEAD); tag="v1.0.$code"
gh release view "$tag" -R penlab-app/penlab >/dev/null 2>&1 && { echo "$tag already exists." >&2; exit 1; }
./gradlew -q :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
signer=$("$ANDROID_HOME"/build-tools/*/apksigner verify --print-certs "$apk" | grep -m1 'certificate DN' || true)
case "$signer" in *"CN=PenLab"*) ;; *) echo "Not signed with the PenLab key: $signer" >&2; exit 1;; esac
out="app/build/outputs/apk/release/penlab-1.0.$code.apk"; cp "$apk" "$out"
gh release create "$tag" "$out" -R penlab-app/penlab --target "$(git rev-parse HEAD)" --title "PenLab 1.0.$code" --notes "$notes

Build $hash. Install: Settings › Updates › Check for updates (or open this APK on the tablet)."
echo "Published $tag"
