# Publishing your plugin

PenLab has no plugin store. A plugin is an APK that you hand to people, usually through GitHub Releases. This page covers building a release, signing it, how users install and update it, and what you can and cannot rely on when PenLab changes.

## Build a release APK

1. Use your own **permanent** `applicationId`. It is the plugin's identity on a device: Android matches updates by it, and PenLab remembers the user's on/off choice and consent by it. Changing it later makes your plugin a different plugin, and users have to install and consent again.
2. Raise `versionCode` for every release. Android refuses to install an update with the same or a lower `versionCode`. `versionName` is what people read (for example `1.1.0`).
3. Sign with **your own key**, and keep that key for the life of the plugin: Android refuses an update signed with a different key. Back it up, and never commit it.

Create a key once:

```sh
keytool -genkeypair -v -keystore my-plugin.jks -alias my-plugin -keyalg RSA -keysize 4096 -validity 10000
```

and configure the release build to use it, reading the secrets from outside the repository (environment variables here):

```kotlin
android {
  signingConfigs {
    // Only defined when the environment provides the key, so debug builds work without it.
    System.getenv("PLUGIN_KEYSTORE")?.let { keystore ->
      create("release") {
        storeFile = file(keystore)
        storePassword = System.getenv("PLUGIN_STORE_PASSWORD")
        keyAlias = "my-plugin"
        keyPassword = System.getenv("PLUGIN_KEY_PASSWORD")
      }
    }
  }
  buildTypes {
    release { signingConfigs.findByName("release")?.let { signingConfig = it } }
  }
}
```

Then build:

```sh
./gradlew :my-plugin:assembleRelease
```

The signed APK is in `my-plugin/build/outputs/apk/release/`. You can check the signature with `apksigner verify --print-certs <apk>` from the Android build tools.

!!! warning "The sample's signing code is not for you"
    `sample-plugin/build.gradle.kts` signs with the PenLab maintainers' shared key when it finds it on the build machine, and falls back to the debug key otherwise. That is how their plugins become Trusted. You cannot use it; a debug-signed APK is fine for testing but not for distribution (it changes with the build machine, so updates would be refused).

Before you ship, build the release variant and test it on a device, not just debug: shrinking can remove icons that are looked up by name (see [icons](manifest.md#icons)).

## Why users see "Not verified"

PenLab labels a plugin **Trusted** only when it is signed with the same certificate as PenLab itself. A plugin published by anyone else is "Not verified: from another developer", starts switched off, and asks the user for consent once. That is the intended behaviour, not something you can fix. Explain it in your README so users know what to expect: switch on in **Settings › Plugins**, accept the dialog.

## Put it on GitHub Releases

A simple, reliable way to publish:

1. Tag the release (`v1.0.0`) and push the tag.
2. Create a GitHub release for the tag and attach the signed APK.
3. Put the APK's SHA-256 in the release notes so users can verify the download:

```sh
sha256sum my-plugin-1.0.0.apk
gh release create v1.0.0 my-plugin-1.0.0.apk --title "My plugin 1.0.0" --notes "What changed. SHA-256: <the hash>"
```

In your README, state which PenLab version(s) you tested, what the plugin sends over the network (if anything), and what permissions it declares.

## How users install it

- **From a file, inside PenLab.** **Settings › Plugins › Install a plugin from a file**: pick the APK (from Downloads, Drive, a chat) and confirm Android's installer. The first time, Android asks the user to allow **Install unknown apps** for PenLab. PenLab copies the file into its cache and hands it to Android's own installer; Android asks before every install.
- **Like any APK.** Open the file, or `adb install`.
- **With Obtainium.** Obtainium is a third-party app that tracks GitHub releases and updates APKs from them. A user adds your repository's URL in Obtainium, and it installs and updates the plugin from your releases. PenLab does not integrate with Obtainium; it simply finds the plugin once it is installed. This works best when each release has a single `.apk` asset.

After installing, PenLab picks the plugin up the next time it is in front (or at once, if it is open).

## Updating

Publish a new release with a higher `versionCode`, signed with the **same key**, with the **same `applicationId`**. Installing it over the old one:

- keeps the plugin's on/off choice and consent (stored per package name),
- makes PenLab rescan while it is open (it listens for package replacement),
- needs no change in PenLab.

PenLab checks only **its own** releases for updates; it does not look for plugin updates. Users update a plugin by installing a newer APK (by hand, or automatically through Obtainium).

If your update changes the manifest, PenLab reads the new one at the next scan. Capabilities you remove disappear from the menus. Anything your plugin already placed on a page stays: it is ordinary page content.

## Uninstalling

The user opens **Settings › Plugins**, taps **Details** on the plugin and **Uninstall**, then confirms Android's prompt. It can also be removed like any app. The plugin's entries vanish; what it placed on pages (text, pictures, ink) stays, because PenLab turned those into its own page content. Only items with a custom `typeId` (drawn as a grey box) would stay as boxes.

## Compatibility

The repository has **no written compatibility policy** for the plugin API. What follows is what the code does today, and what is therefore not guaranteed.

What the code does:

- PenLab loads a plugin only when its manifest `apiVersion` (and the service's `apiVersion()`) equal the bridge version PenLab speaks, now **2**. The match is exact; there is no "compatible range".
- So far, new abilities have been added **without** a new bridge version, advertised instead by `strokesFormat`, `itemsFormat` and `hostFeatures`. A plugin built earlier keeps working because it ignores what it does not know, and PenLab ignores unknown manifest kinds and unknown fields.
- A change that is not additive (a different meaning for a field, a removed field, a different file format, a new required step) would need a new bridge version. PenLab would then refuse plugins of the old version with "Cannot be used: needs bridge API 2, this PenLab speaks 3".
- The strokes file carries its own version, and a reader rejects a newer one.

What is **not** promised:

- That a future PenLab will keep speaking bridge version 2, or load version-2 plugins next to a newer version. The code gives no such mechanism today.
- That the SDK's class names, helper functions and constants stay as they are. Only the wire contract is versioned; the Kotlin API of `plugin-sdk` is not.
- That the in-process `plugin-api` interfaces (including those marked "not wired" in [capabilities](capabilities.md#what-plugin-apps-cannot-do)) will ever become available to plugin apps.
- That `recogniser` will be hosted, or that menus, placements and icons keep their current look.
- Any particular behaviour on versions of PenLab older than the one you tested.

Practical advice: pin the SDK you built against, test on each PenLab release you care about, check `strokesFormat`, `itemsFormat` and `hostFeatures` before using a newer feature (and degrade with a clear `PluginResult.Error`), and follow the project's releases.

## Licence

PenLab is free software under the GNU General Public License v3.0. The plugin SDK is a module in that repository and its code is compiled into your APK. The repository does not state a separate, more permissive licence for the SDK modules, so assume that GPL-3.0 applies to a plugin that includes them, and that you must offer the plugin's source to the people you give the APK to under the same terms. If you intend a different licence, ask the maintainers first. This is not legal advice.

## Release checklist

- [ ] Permanent `applicationId` and manifest `id`, different from the sample's.
- [ ] `versionCode` raised, `versionName` set.
- [ ] Signed with your long-term key (backed up, not in the repository).
- [ ] Release variant tested on a device, with shrinking if you use it.
- [ ] `permissions` in the JSON match what you use; README says what is sent where.
- [ ] Source available under a GPL-compatible licence.
- [ ] GitHub release with one APK and its SHA-256.
- [ ] Tested on the current PenLab release, with the version noted in the README.
