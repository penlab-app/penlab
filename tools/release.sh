#!/usr/bin/env bash
# Publishes a PenLab release that the in-app updater (Settings › Updates) and Obtainium both find.
#
#   tools/release.sh 0.1.1 "What changed, one line per item"
#   tools/release.sh 0.2.0-beta.1 "..."      (a version with "-" becomes a GitHub pre-release)
#
# 1. Checks the version (MAJOR.MINOR.PATCH, optional -pre), a clean working tree (untracked files too), and that the tag is new.
# 2. Tags HEAD v<version>, so the build's versionName is exactly <version> (app/build.gradle.kts).
# 3. Builds the release APK (needs the shared key in ~/.config/penlab/keystore.properties, or every
#    user's update is refused as "signed differently"); checks the signer is CN=PenLab and the version.
# 4. Pushes the tag and creates the GitHub release on penlab-app/penlab with the APK and its SHA-256.
# The release is PUBLIC (the repo is). Plugin APKs are never attached here.
# If anything fails after step 2, the tag is removed again (from origin too, if it was pushed).
set -euo pipefail
cd "$(dirname "$0")/.."
ver="${1:?usage: tools/release.sh <version, e.g. 0.1.1> \"release notes\"}"
notes="${2:?usage: tools/release.sh <version> \"release notes\"}"
[[ "$ver" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || { echo "Version must look like 0.1.1 or 0.2.0-beta.1" >&2; exit 1; }
tag="v$ver"; repo=penlab-app/penlab
# Untracked files count too: a stray source file under app/ would be built into the APK without being in the tag.
[ -z "$(git status --porcelain --untracked-files=normal)" ] || { echo "Commit first (or remove untracked files): the release must be exactly the tagged commit." >&2; git status --short >&2; exit 1; }
[ -n "${ANDROID_HOME:-}" ] || { echo "ANDROID_HOME is not set (apksigner and aapt2 come from it)." >&2; exit 1; }
git rev-parse -q --verify "refs/tags/$tag" >/dev/null && { echo "Tag $tag already exists." >&2; exit 1; }
gh release view "$tag" -R "$repo" >/dev/null 2>&1 && { echo "Release $tag already exists." >&2; exit 1; }

git tag "$tag"
# From here on, any way out other than the very end undoes the tag: an EXIT trap, because an ERR trap misses some exits
# (a `set -u` error on an unset variable). The remote tag is deleted only if this run pushed it.
published=0; pushed=0
undo_tag() {
  [ "$published" = 1 ] && return
  echo "Failed: removing local tag $tag" >&2
  git tag -d "$tag" >/dev/null 2>&1 || true
  if [ "$pushed" = 1 ]; then
    echo "Removing the pushed tag $tag from origin" >&2
    git push -q origin ":refs/tags/$tag" || echo "Could not remove it: run  git push origin :refs/tags/$tag" >&2
    gh release view "$tag" -R "$repo" >/dev/null 2>&1 && echo "A release $tag exists on GitHub: check it, and delete it with  gh release delete $tag -R $repo" >&2
  fi
}
trap undo_tag EXIT
./gradlew -q :app:assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
bt=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
signer=$("$bt"/apksigner verify --print-certs "$apk" | grep -m1 'certificate DN' || true)
case "$signer" in *"CN=PenLab"*) ;; *) echo "Not signed with the PenLab key: $signer" >&2; false;; esac
# Two keys, one history. 0.1.0-0.1.2 were signed with the first key (26 Nov 2026); 0.1.3 with a second one (5 Dec,
# also used by the plugins' CI). Both say CN=PenLab, and Android refuses an update signed by a different key
# ("package conflicts with an existing package"). The fix is Android's key rotation: the APK is signed with the new
# key AND carries a proof, signed by the old key, that the key changed. Phones with either version then update.
# Needs the old key's keystore.properties and the rotation proof (made once with `apksigner rotate`), both outside git.
old_props="${PENLAB_OLD_KEYSTORE:-$HOME/.config/penlab/old-2026-11-26/keystore.properties}"
new_props="${PENLAB_KEYSTORE:-$HOME/.config/penlab/keystore.properties}"
lineage="${PENLAB_LINEAGE:-$HOME/.config/penlab/lineage-2026-11-26-to-2026-12-05.bin}"
[ -f "$old_props" ] && [ -f "$lineage" ] || { echo "Missing the old key ($old_props) or the rotation proof ($lineage)." >&2; false; }
prop() { sed -n "s/^$2=//p" "$1"; }
OLD_SP=$(prop "$old_props" storePassword) OLD_KP=$(prop "$old_props" keyPassword) \
NEW_SP=$(prop "$new_props" storePassword) NEW_KP=$(prop "$new_props" keyPassword) \
"$bt"/apksigner sign --lineage "$lineage" --rotation-min-sdk-version 28 \
  --ks "$(prop "$old_props" storeFile)" --ks-key-alias "$(prop "$old_props" keyAlias)" --ks-pass env:OLD_SP --key-pass env:OLD_KP \
  --next-signer --ks "$(prop "$new_props" storeFile)" --ks-key-alias "$(prop "$new_props" keyAlias)" --ks-pass env:NEW_SP --key-pass env:NEW_KP "$apk"
# Check the exact certificates, not the name: current signer = the new key, and the proof starts at the old key.
new_key=f67d57255a50ebaa28296b70e3b94446ab879937c4dab121203e8dd809be11f5
old_key=357ee52900e5deb6b1e24d0bf71ae80124383ab79ff10d78b9a4a5f50f772f33
got=$("$bt"/apksigner verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
[ "$got" = "$new_key" ] || { echo "Signed with key $got, expected $new_key: users could not update." >&2; false; }
"$bt"/apksigner lineage --in "$apk" --print-certs | grep -q "$old_key" || { echo "The APK carries no rotation proof from the old key: 0.1.2 users could not update." >&2; false; }

built=$("$bt"/aapt2 dump badging "$apk" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
[ "$built" = "$ver" ] || { echo "APK says versionName '$built', expected '$ver'" >&2; false; }

out="app/build/outputs/apk/release/penlab-$ver.apk"; cp "$apk" "$out"
sha=$(sha256sum "$out" | cut -d' ' -f1)
pre=(); [[ "$ver" == *-* ]] && pre=(--prerelease)
git push -q origin "$tag"
pushed=1
gh release create "$tag" "$out" -R "$repo" --verify-tag "${pre[@]}" --title "PenLab $ver" --notes "$notes

Install: open the APK on the tablet, or add https://github.com/$repo in Obtainium. Already installed: Settings › Updates › Check for updates.
SHA-256 of penlab-$ver.apk: $sha"
published=1
echo "Published $tag ($sha)"
