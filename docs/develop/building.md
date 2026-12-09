# Building and releasing

How to build PenLab from source, run its tests, make a test copy that sits beside your real app, and publish a release.

## Requirements

- **JDK 17 or newer.** The project targets Java 17 (`jvmToolchain(17)`), and the Gradle `foojay` resolver can download a matching JDK for you if you do not have one.
- **Android SDK with platform 36** (`compileSdk` and `targetSdk` are 36; `minSdk` is 30, so PenLab runs on Android 11 and newer). Set the SDK location with `sdk.dir` in `local.properties`, or the `ANDROID_HOME` environment variable. Android Studio is optional.
- **Git, with the full history and tags.** The version comes from git (see below).
- The **Gradle wrapper** is included (`./gradlew`, Gradle 9.1). There is nothing to install.

Other versions are pinned in `gradle/libs.versions.toml` (Android Gradle Plugin 9.0.1, Kotlin 2.3.20, Jetpack Ink 1.1.0-alpha13, ML Kit Digital Ink 19.0.0, Compose BOM 2026.03.01).

## Build

From the repository root:

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

The **release** build is the one to use for daily writing: it is shrunk with R8 and not debuggable, which makes Compose and the ink code noticeably faster than a debug build. Test tool switching and gestures on it, not only on debug, because some bugs only show up with R8 on.

To install on a connected tablet:

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

!!! warning "Signing"
    If the PenLab signing key is not present on your machine, both build types fall back to the local **debug key**. That is fine for your own tablet, but a copy built this way **cannot be updated over an official release** (Android requires the same key). Use your own signing configuration before you hand a build to anyone.

## Tests and lint

```sh
./gradlew :app:testDebugUnitTest     # the app's unit tests
./gradlew testDebugUnitTest          # every module (app, plugin-api, plugin-sdk)
./gradlew lintRelease                # Android lint
```

Tests run on the JVM against `android.jar` stubs, with `isReturnDefaultValues = true` so plain logic that logs or uses `RectF` can still be tested. Tests that parse JSON use the real `org.json` library (the stub in `android.jar` does nothing). Anything that touches the native Jetpack Ink library cannot run on the JVM, which is why pure logic is kept in separate small files.

## A test copy beside your real app

To test a true first run without touching your own notebooks, install a throwaway copy with a different application id:

```sh
./gradlew installDebug -Ppenlab.idSuffix=.fresh
```

This builds `dev.penlab.app.fresh`. It installs next to the real app, has its own settings, and keeps its notebooks in `Documents/PenLab.fresh`, so granting it **All files access** can never touch the real `Documents/PenLab`. **Never hand such a build to anyone.**

## One CPU architecture

For smaller, faster wireless installs while developing, build for one ABI:

```sh
./gradlew assembleRelease -Ppenlab.abi=arm64-v8a
```

Normal builds are universal. The option adds an NDK ABI filter only; it does not mark the APK test-only.

## How versions come from git

`app/build.gradle.kts` reads the version from git, so there is no version number to edit.

- **`versionName`** comes from the newest tag that looks like `v<MAJOR>.<MINOR>.<PATCH>` (optionally `-pre`, for example `v0.2.0-beta.1`).
    - A build exactly **at** a tag is just that number, for example `0.1.1`. This is what the in-app updater and Obtainium compare with the release.
    - A build some commits after a tag is `0.1.1+3.abc1234`: the part after `+` is build metadata (commits since the tag, then the commit id) and is ignored when versions are compared.
    - With no tags, or no git (a source zip), it is `0.0.0+<count>.<hash>`.
- **`versionCode`** is the number of commits on the current branch (`git rev-list --count HEAD`), so it only goes up. Android refuses a lower one, so a build from an older branch is a downgrade (`adb install -r -d` for developers; the in-app updater only ever offers newer releases).

Because of this, build from a **full clone**. A shallow clone gives the wrong commit count and no tags.

## Releasing

Releases are made with `tools/release.sh`:

```sh
tools/release.sh 0.1.2 "Fixed the eraser on dotted paper.
Added Cornell paper to the new-notebook dialog."
tools/release.sh 0.2.0-beta.1 "..."     # a version with "-" becomes a GitHub pre-release
```

The script, in order:

1. Checks that the version looks like `0.1.1` or `0.2.0-beta.1`, that the working tree is clean, and that neither the tag nor the GitHub release exists yet.
2. Tags `HEAD` as `v<version>`, so the build's `versionName` is exactly `<version>`.
3. Builds the release APK (`:app:assembleRelease`) and **checks** that it is signed by `CN=PenLab` and that the APK's `versionName` equals the version you asked for. If either check fails, it removes the local tag and stops.
4. Copies the APK to `penlab-<version>.apk`, pushes the tag, and creates the GitHub release on `penlab-app/penlab` with that APK, your notes, install hints and the file's **SHA-256**.

It needs the `gh` command-line tool logged in with access to the repository, `ANDROID_HOME` set (it uses `apksigner` and `aapt2` from the newest build-tools), and the signing key.

!!! danger "The signing key never goes in the repository"
    Releases must be signed with the **shared PenLab key**, because Android only updates an app with a file signed by the same key. If a release is signed with another key, every user's update is refused as "signed differently".

    The key lives **outside the repository**. `app/build.gradle.kts` reads a file called `keystore.properties` from `~/.config/penlab/keystore.properties`, or from the path in the `PENLAB_KEYSTORE` environment variable. The file has four keys: `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. Keep it, and the keystore it points to, private and backed up. Do not commit either.

The release is public, because the repository is. **Plugin APKs are never attached** to a release.

After a release, check it from a tablet: **Settings › Updates › Check for updates** should offer the new version, and Obtainium should see it too.
