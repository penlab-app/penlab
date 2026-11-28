#!/usr/bin/env bash
# Publishes a PenLab release that the in-app updater (Settings › Updates) and Obtainium both find.
#
#   tools/release.sh 0.1.1 "What changed, one line per item"
#   tools/release.sh 0.2.0-beta.1 "..."      (a version with "-" becomes a GitHub pre-release)
#
# 1. Checks the version (MAJOR.MINOR.PATCH, optional -pre), a clean working tree, and that the tag is new.
# 2. Tags HEAD v<version>, so the build's versionName is exactly <version> (app/build.gradle.kts).
# 3. Builds the release APK (needs the shared key in ~/.config/penlab/keystore.properties, or every
#    user's update is refused as "signed differently"); checks the signer is CN=PenLab and the version.
# 4. Pushes the tag and creates the GitHub release on penlab-app/penlab with the APK and its SHA-256.
# The release is PUBLIC (the repo is). Plugin APKs are never attached here.
set -euo pipefail
cd "$(dirname "$0")/.."
ver="${1:?usage: tools/release.sh <version, e.g. 0.1.1> \"release notes\"}"
notes="${2:?usage: tools/release.sh <version> \"release notes\"}"
[[ "$ver" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || { echo "Version must look like 0.1.1 or 0.2.0-beta.1" >&2; exit 1; }
tag="v$ver"; repo=penlab-app/penlab
[ -z "$(git status --porcelain --untracked-files=no)" ] || { echo "Commit first: the version comes from git." >&2; exit 1; }
git rev-parse -q --verify "refs/tags/$tag" >/dev/null && { echo "Tag $tag already exists." >&2; exit 1; }
gh release view "$tag" -R "$repo" >/dev/null 2>&1 && { echo "Release $tag already exists." >&2; exit 1; }

git tag "$tag"
trap 'echo "Failed: removing local tag $tag" >&2; git tag -d "$tag" >/dev/null' ERR
./gradlew -q :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
signer=$("$bt"/apksigner verify --print-certs "$apk" | grep -m1 'certificate DN' || true)
case "$signer" in *"CN=PenLab"*) ;; *) echo "Not signed with the PenLab key: $signer" >&2; false;; esac
built=$("$bt"/aapt2 dump badging "$apk" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
[ "$built" = "$ver" ] || { echo "APK says versionName '$built', expected '$ver'" >&2; false; }

out="app/build/outputs/apk/release/penlab-$ver.apk"; cp "$apk" "$out"
sha=$(sha256sum "$out" | cut -d' ' -f1)
pre=(); [[ "$ver" == *-* ]] && pre=(--prerelease)
git push -q origin "$tag"
trap - ERR
gh release create "$tag" "$out" -R "$repo" --verify-tag "${pre[@]}" --title "PenLab $ver" --notes "$notes

Install: open the APK on the tablet, or add https://github.com/$repo in Obtainium. Already installed: Settings › Updates › Check for updates.
SHA-256 of penlab-$ver.apk: $sha"
echo "Published $tag ($sha)"
