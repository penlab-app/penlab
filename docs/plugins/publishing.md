# Publishing your plugin

A plugin is an APK. You can hand it to people yourself, usually through GitHub Releases, or have it listed in PenLab's catalog (**Settings › Plugins › Get plugins**), which installs and updates it with a tap. This page covers building a release, signing it, how users install and update it, the catalog, and what you can and cannot rely on when PenLab changes.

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

- **From the catalog, inside PenLab.** **Settings › Plugins › Get plugins** lists the plugins of the `penlab-app/plugins` repository and installs one with a tap. See [The catalog](#the-catalog) below.
- **From a file, inside PenLab.** **Settings › Plugins › Install a plugin from a file**: pick the APK (from Downloads, Drive, a chat) and confirm Android's installer. The first time, Android asks the user to allow **Install unknown apps** for PenLab. PenLab copies the file into its cache and hands it to Android's own installer; Android asks before every install.
- **Like any APK.** Open the file, or `adb install`.
- **With Obtainium.** Obtainium is a third-party app that tracks GitHub releases and updates APKs from them. A user adds your repository's URL in Obtainium, and it installs and updates the plugin from your releases. PenLab does not integrate with Obtainium; it simply finds the plugin once it is installed. This works best when each release has a single `.apk` asset.

After installing, PenLab picks the plugin up the next time it is in front (or at once, if it is open).

## Updating

Publish a new release with a higher `versionCode`, signed with the **same key**, with the **same `applicationId`**. Installing it over the old one:

- keeps the plugin's on/off choice and consent (stored per package name),
- makes PenLab rescan while it is open (it listens for package replacement),
- needs no change in PenLab.

PenLab's daily update check looks only at **its own** releases. For plugins listed in the catalog, **Get plugins** shows **Update** when the catalog lists a higher `versionCode` than the installed one (checked when the user opens the page; there is no background check). Other plugins are updated by installing a newer APK (by hand, or automatically through Obtainium).

If your update changes the manifest, PenLab reads the new one at the next scan. Capabilities you remove disappear from the menus. Anything your plugin already placed on a page stays: it is ordinary page content.

## The catalog

**Get plugins** reads one file, `index.json`, from the newest release of the `penlab-app/plugins` repository:

```
https://github.com/penlab-app/plugins/releases/latest/download/index.json
```

That repository's CI builds each plugin, attaches the APKs to a release and writes the index. Its format (format version 1):

```json
{"formatVersion": 1, "generatedAt": "2026-12-07T10:00:00Z", "release": "<tag>",
 "plugins": [{"packageName": "org.example.wordcount", "pluginId": "wordcount", "name": "Word count",
   "summary": "Counts the words you wrote.", "versionCode": 12, "versionName": "0.3.0",
   "apk": "wordcount.apk", "url": "https://github.com/penlab-app/plugins/releases/download/<tag>/wordcount.apk",
   "sha256": "<hex>", "sizeBytes": 1234567, "signingCertSha256": "<hex>", "minHostApi": 2,
   "store": {"tagline": "Counts the words you wrote on each page.", "category": "Writing",
     "description": ["A few short paragraphs."], "features": ["What it can do, one sentence each"],
     "permissions": [{"name": "network", "label": "Internet", "why": "What it is used for."}],
     "whatsNew": {"version": "0.3", "items": ["What changed in 0.3.x"]},
     "requirements": ["PenLab 0.1.4 or newer"], "license": "MIT.", "sourceUrl": "https://...",
     "icon": {"url": "https://github.com/penlab-app/plugins/releases/download/<tag>/wordcount-icon.png", "width": 512, "height": 512},
     "screenshots": [{"url": "https://github.com/penlab-app/plugins/releases/download/<tag>/wordcount-shot-1.png", "width": 2560, "height": 1600, "caption": "..."}],
     "clips": [{"url": "https://github.com/penlab-app/plugins/releases/download/<tag>/wordcount-clip-1.mp4", "poster": "https://github.com/penlab-app/plugins/releases/download/<tag>/wordcount-clip-1.webp", "width": 960, "height": 600, "bytes": 412345, "sha256": "<hex>", "caption": "..."}],
     "updated": "2026-12-08"}}]}
```

`store` (optional) is the plugin's page in **Get plugins**. The plugins repository writes it from a `store/listing.json` kept next to each plugin's code (plus an optional `store/icon.png` and `store/screenshots/`), and publishes the pictures as files of the same release. PenLab 0.1.3 and 0.1.4 ignore `store` (unknown fields) and show `name` and `summary`; when a plugin's manifest has no summary, the index uses the tagline there so those versions still show a line.

What PenLab does with it (code: `app/.../plugins/catalog/`):

- **Addresses.** The index and every `url` must be `https://github.com/penlab-app/plugins/...`. Redirects are followed by hand and only to that repository or to GitHub's file hosts (`release-assets.githubusercontent.com`, `objects.githubusercontent.com`). Anything else is refused. An entry with another address is left out.
- **Sizes.** The index may be at most 256 KB, an APK at most 150 MB, enforced while downloading.
- **Checks before installing.** The download must have exactly `sizeBytes` bytes and the given `sha256`; the file must be the app `packageName`, signed with the certificate `signingCertSha256` (SHA-256 of the signing certificate, as `apksigner verify --print-certs` prints it; colons and upper case are accepted). If not, nothing is installed. After installing, the certificate is checked again; a plugin that fails is kept off.
- **Compatibility.** Entries with `minHostApi` above the bridge version PenLab speaks (now **2**) are not shown (the page says how many need a newer PenLab). A `formatVersion` above 1 makes the page ask the user to update PenLab.
- **Leniency.** Unknown fields are ignored. A malformed entry is left out; the others are still listed. `summary`, `versionName`, `pluginId` and `minHostApi` are optional (`minHostApi` defaults to 1). The `apk` field is informational: PenLab names the downloaded file by its SHA-256.
- **Store pages.** `store` is read on its own after the entry's checks (`CatalogListing.kt`): a missing or broken `store`, or a bad field in it, never hides the plugin; that field is dropped and the page falls back to name and summary. Picture addresses must pass the same address rule as an APK and are fetched with the same redirect checks, at most 2 MB each. `whatsNew` is shown only when `version` is the series of `versionName` ("0.3" for 0.3.31). `accent` is carried but not drawn (the store uses PenLab's own colours). `clips` (at most 4, see [Store clips](store-clips.md)) are short silent MP4s shown before the screenshots; each is downloaded only while the plugin's page shows it, at most 1.5 MB, and kept only when it has exactly `bytes` bytes and the given `sha256`. `CatalogBackwardsCompatTest` reads an index made by the plugins repository's script with a frozen copy of the 0.1.4 reader.
- **Install.** Android's PackageInstaller session API, with the expected package name, so Android itself refuses another app. Android asks the user to confirm; PenLab holds `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, so Android may skip the prompt for an update of a plugin PenLab installed.
- **Privacy.** One anonymous GET for the index when the user opens the page, one per store picture and clip shown (icons on the list, screenshots, clips and their posters on a plugin's page; pictures kept in memory for the session, the last few clips in the app's cache), and one per install; User-Agent `PenLab-Android`, no cookies, nothing about the user.

### Testing the catalog (debug builds)

A **debug** build of PenLab (`./gradlew :app:assembleDebug`) has a field at the bottom of **Get plugins**, "Debug build: test catalog address". Type the address of a test `index.json` and tap **Use**; empty means the real catalog. The test address's origin (scheme, host and port) is then allowed for the index and the APKs it lists, and debug builds accept plain `http`. Release builds have neither the field nor the override (the code lives in `app/src/debug`, with an empty twin in `app/src/release`).

For example, with a plugin APK on a laptop and the tablet on `adb`:

```sh
mkdir catalog-test && cp my-plugin.apk catalog-test/ && cd catalog-test
sha256sum my-plugin.apk                     # -> "sha256"
stat -c %s my-plugin.apk                    # -> "sizeBytes"
apksigner verify --print-certs my-plugin.apk | grep SHA-256   # -> "signingCertSha256"
aapt2 dump badging my-plugin.apk | head -1  # -> packageName, versionCode, versionName
# write index.json with "url": "http://localhost:8765/my-plugin.apk", then:
adb reverse tcp:8765 tcp:8765
python3 -m http.server 8765
```

and use `http://localhost:8765/index.json` as the test address.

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
- [ ] GitHub release with one APK and its SHA-256 (or the plugin added to the `penlab-app/plugins` catalog).
- [ ] Tested on the current PenLab release, with the version noted in the README.
