# Quickstart: your first plugin

In this tutorial you build a small plugin app from the repository's `sample-plugin`, install it, switch it on and see its entries in PenLab's menus. It has two capabilities:

- **Count strokes**, a page action that reports how many strokes (and points) are selected.
- **Hello screen**, a screen that puts a text box on the page.

Everything below is taken from the real sample. The sample's own page action is called "Word count" but, despite the name, it counts strokes and points (counting words would need handwriting recognition); this tutorial gives it an honest name.

!!! note "Not compiled here"
    The commands and code on this page follow the sample module line by line, but the documentation itself was not run through a build. If something does not compile, compare with `sample-plugin/` in the repository, which is built with the app.

## Before you start

- JDK 17 or newer and the Android SDK with platform 36 (set `sdk.dir` in `local.properties` or `ANDROID_HOME`).
- PenLab installed on a tablet or emulator running Android 11 (API 30) or newer. Get the APK from the project's GitHub Releases page.
- `adb` if you want to install from the command line (you can also install from a file on the device).

## Get the SDK

A plugin app depends on the `plugin-sdk` module (package `dev.penlab.sdk`). It does **not** depend on `plugin-api`.

**There is no published Maven artifact for the SDK.** Do not look for a `dev.penlab:plugin-sdk` coordinate: it does not exist. Today you have these routes.

### Route A: add your plugin as a module of a PenLab checkout (recommended)

This is how `sample-plugin` itself is built: `settings.gradle.kts` includes `:plugin-sdk` and `:sample-plugin`, and the sample declares `implementation(project(":plugin-sdk"))`. Clone the repository and add your module next to the sample. It reuses the repository's Gradle wrapper, version catalog (`gradle/libs.versions.toml`: Android Gradle Plugin 9.0.1 with built-in Kotlin, compileSdk 36) and settings. This tutorial uses this route.

### Route B: copy the SDK module into your own project

Copy the `plugin-sdk` folder (`src/main/aidl`, `src/main/kotlin`, `src/main/AndroidManifest.xml`) into your project as a module named `plugin-sdk`, and give it a build file that does not need PenLab's version catalog:

```kotlin
// plugin-sdk/build.gradle.kts
plugins { id("com.android.library") }

android {
  namespace = "dev.penlab.sdk"
  compileSdk = 36
  defaultConfig { minSdk = 30 }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    aidl = true
    buildConfig = false
  }
}

kotlin { jvmToolchain(17) }
```

This assumes the same toolchain as the repository (Android Gradle Plugin 9.x, whose built-in Kotlin support is why the repository's modules apply no separate Kotlin plugin; with older Android Gradle Plugin versions you must also apply `org.jetbrains.kotlin.android`). Remember to copy updates when the SDK changes, and see [licence](publishing.md#licence).

### Route C: a Gradle composite build

You can also point your project at a checkout with `includeBuild` and a dependency substitution for the `plugin-sdk` project. This is the route the maintainers' design notes intend for separate plugin repositories, but it is **untested in this documentation**; use route A or B if you want a known-good setup.

## Step 1: create the module

```sh
git clone https://github.com/penlab-app/penlab.git
cd penlab
cp -r sample-plugin first-plugin
```

Add the module to `settings.gradle.kts` (next to the existing `include` lines):

```kotlin
include(":first-plugin")
```

In the new module, rename the source folder to match the package you choose, and rename the icon so the file names match the manifest:

```sh
cd first-plugin/src/main
mkdir -p kotlin/dev/example/penlab
mv kotlin/dev/penlab/sample kotlin/dev/example/penlab/first
rmdir kotlin/dev/penlab
mv res/drawable/ic_wordcount.xml res/drawable/ic_count.xml
```

!!! warning "Change the ids, or you collide with the sample"
    The sample's package name is `dev.penlab.sample` and its manifest id is `dev.penlab.sample`. PenLab keys a plugin's on/off choice by package name and uses the manifest `id` internally, and a second plugin with an id that is already in use is skipped. Use your own reverse-domain names everywhere, as below.

## Step 2: the build file

Replace `first-plugin/build.gradle.kts` with a trimmed version. (The sample's build file also contains optional signing code for the PenLab maintainers' shared key, which you cannot use.)

```kotlin
plugins {
  alias(libs.plugins.android.application)
}

android {
  namespace = "dev.example.penlab.first"
  compileSdk = 36
  defaultConfig {
    applicationId = "dev.example.penlab.first"
    minSdk = 30
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"
  }

  buildTypes {
    release {
      // Nothing to shrink in a plugin this small. For a real release, sign with your own key (see Publishing).
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    buildConfig = false
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":plugin-sdk"))
}
```

The only dependency is the SDK. It brings in everything the plugin needs: the AIDL interface, the service base class, the screen helpers, a `<queries>` entry for PenLab and a content provider for screen results (both merged into your manifest automatically).

## Step 3: the Android manifest

`first-plugin/src/main/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <!-- No launcher activity on purpose: a plugin lives inside PenLab's menus, not on the home screen. -->
    <application
        android:allowBackup="false"
        android:icon="@drawable/ic_plugin"
        android:label="@string/app_name"
        android:theme="@android:style/Theme.DeviceDefault.Light.NoActionBar">

        <!-- How PenLab finds this plugin: this action plus the manifest in res/raw/penlab_plugin.json. -->
        <service
            android:name=".FirstService"
            android:exported="true">
            <intent-filter>
                <action android:name="dev.penlab.PLUGIN" />
            </intent-filter>
            <meta-data
                android:name="dev.penlab.plugin.manifest"
                android:resource="@raw/penlab_plugin" />
        </service>

        <!-- The "Hello screen" capability; exported so PenLab can start it, and it checks who did. -->
        <activity
            android:name=".HelloActivity"
            android:exported="true"
            android:label="@string/hello_label" />
    </application>

</manifest>
```

What each part is for:

| Entry | Why |
|---|---|
| `<service ... exported="true">` | PenLab binds it. If it is not exported, PenLab ignores it. |
| `<action android:name="dev.penlab.PLUGIN" />` | How PenLab finds plugins (`PenLabBridge.ACTION`). |
| `<meta-data android:name="dev.penlab.plugin.manifest" ...>` | Points at the [JSON manifest](manifest.md) (`PenLabBridge.META_MANIFEST`). |
| `<activity ... exported="true">` | A screen's activity is started by PenLab by name, so it must be exported. It checks the caller itself. |
| No launcher activity | Optional, but typical: the plugin has nothing to open by itself. |
| No `<uses-permission>` | This plugin needs none. Add what you need, such as `INTERNET`, and also say so in `permissions` in the JSON. |

## Step 4: the plugin manifest

`first-plugin/src/main/res/raw/penlab_plugin.json`:

```json
{
  "id": "dev.example.penlab.first",
  "name": "My first plugin",
  "apiVersion": 2,
  "capabilities": [
    { "kind": "pageAction", "id": "count", "label": "Count strokes", "icon": "@drawable/ic_count", "selection": "required" },
    { "kind": "screen", "id": "hello", "label": "Hello screen", "activity": "dev.example.penlab.first.HelloActivity", "placement": "moreMenu" }
  ],
  "permissions": []
}
```

`selection: "required"` means the page action is offered only in the lasso menu, when something is selected. The screen is placed in the toolbar's More panel. The full set of fields is in the [manifest reference](manifest.md).

## Step 5: the strings

`first-plugin/src/main/res/values/strings.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">My first plugin</string>
    <string name="hello_label">Hello screen</string>
    <string name="hello_button">Put “Hello” on the page</string>
    <string name="hello_cancel">Cancel</string>
    <string name="hello_page">Page %1$d</string>
    <string name="hello_text">Hello from my first plugin</string>
    <plurals name="stroke_count">
        <item quantity="one">%1$d stroke selected (%2$d points)</item>
        <item quantity="other">%1$d strokes selected (%2$d points)</item>
    </plurals>
</resources>
```

The icons (`ic_plugin.xml` for the app, `ic_count.xml` for the menu entry) are already in `res/drawable` from the copy. The menu icon is a single-colour vector: PenLab tints it with its accent colour.

## Step 6: the service

`first-plugin/src/main/kotlin/dev/example/penlab/first/FirstService.kt`:

```kotlin
package dev.example.penlab.first

import dev.penlab.sdk.PenLabPluginService
import dev.penlab.sdk.PluginCall
import dev.penlab.sdk.PluginResult

/**
 * The plugin's service: PenLab binds to it and calls [onRun] for the page actions listed in
 * res/raw/penlab_plugin.json. Screens (see [HelloActivity]) do not come through here.
 */
class FirstService : PenLabPluginService() {
  override fun onRun(call: PluginCall): PluginResult =
    when (call.capabilityId) {
      "count" -> {
        // "selection": "required" in the manifest means PenLab only offers this with ink selected.
        val strokes = call.strokes()
        val points = strokes.sumOf { it.pointCount }
        PluginResult.Text(resources.getQuantityString(R.plurals.stroke_count, strokes.size, strokes.size, points))
      }
      else -> PluginResult.Error("Unknown capability ${call.capabilityId}")
    }
}
```

That is the whole service. `PenLabPluginService` already checks that the caller is PenLab, decodes the request, turns an exception into an error result, and encodes your answer. The `else` branch matters: a capability id you did not expect should return an `Error` rather than crash.

## Step 7: the screen activity {#the-screen-activity}

`first-plugin/src/main/kotlin/dev/example/penlab/first/HelloActivity.kt`. It uses plain views so the plugin needs nothing but the SDK; a real plugin can use any UI toolkit.

??? example "HelloActivity.kt (full file)"

    ```kotlin
    package dev.example.penlab.first

    import android.app.Activity
    import android.content.res.ColorStateList
    import android.graphics.Color
    import android.os.Bundle
    import android.view.Gravity
    import android.view.WindowInsets
    import android.view.WindowInsetsController
    import android.widget.Button
    import android.widget.LinearLayout
    import android.widget.TextView
    import dev.penlab.sdk.PenLabScreenContract
    import dev.penlab.sdk.PluginResult
    import dev.penlab.sdk.ResultItem

    /**
     * A "screen" capability: PenLab starts this activity, the user does something, and the activity hands
     * back what to put on the page. It also shows the theme hook: [PenLabScreenContract.theme] tells the
     * screen whether PenLab is dark or light and what its accent colour is, so the screen can match.
     */
    class HelloActivity : Activity() {
      override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // An exported activity can be started by any app: only PenLab gets an answer.
        if (!PenLabScreenContract.isCalledByPenLab(this)) {
          finish()
          return
        }
        val request = PenLabScreenContract.readRequest(intent)
        val theme = PenLabScreenContract.theme(intent)
        val dp = resources.displayMetrics.density
        val pad = (24 * dp).toInt()

        // Colours derived from the theme: background, text, and a button text colour readable on the accent.
        val background = if (theme.darkUi) 0xFF121417.toInt() else 0xFFF7F8FA.toInt()
        val textColor = if (theme.darkUi) 0xFFE8EAED.toInt() else 0xFF1B1D21.toInt()
        val onAccent = if (isLight(theme.accentArgb)) Color.BLACK else Color.WHITE

        val root =
          LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(background)
            setPadding(pad, pad, pad, pad)
            addView(TextView(context).apply { text = getString(R.string.hello_page, request.pageIndex + 1); textSize = 20f; gravity = Gravity.CENTER; setTextColor(textColor) })
            addView(
              Button(context).apply {
                setText(R.string.hello_button)
                setTextColor(onAccent)
                backgroundTintList = ColorStateList.valueOf(theme.accentArgb)
                setOnClickListener {
                  // A text box 60 x 15 mm; PenLab centres it on the visible page when nothing was selected.
                  val result = PluginResult.Items(listOf(ResultItem.text(getString(R.string.hello_text), 0f, 0f, 60f, 15f)))
                  setResult(RESULT_OK, PenLabScreenContract.resultIntent(this@HelloActivity, result))
                  finish()
                }
              }
            )
            addView(
              Button(context).apply {
                setText(R.string.hello_cancel)
                setTextColor(textColor)
                backgroundTintList = ColorStateList.valueOf(if (theme.darkUi) 0xFF2A2D33.toInt() else 0xFFE3E6EB.toInt())
                setOnClickListener { finish() }
              }
            )
          }
        setContentView(root)

        // Target SDK 36 draws edge to edge: the window has no inset of its own. Keep the content clear of the
        // system bars (the background still paints behind them, so the status bar matches the page).
        root.setOnApplyWindowInsetsListener { view, insets ->
          val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
          view.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
          insets
        }
        // Status/navigation bar icons: dark icons on a light page, light icons on a dark one.
        window.insetsController?.setSystemBarsAppearance(
          if (theme.darkUi) 0 else WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
        )
      }

      /** True if black text is the more readable choice on [argb] (relative luminance above the midpoint). */
      private fun isLight(argb: Int): Boolean {
        fun channel(v: Int): Double = (v / 255.0).let { if (it <= 0.03928) it / 12.92 else Math.pow((it + 0.055) / 1.055, 2.4) }
        val luminance = 0.2126 * channel(Color.red(argb)) + 0.7152 * channel(Color.green(argb)) + 0.0722 * channel(Color.blue(argb))
        return luminance > 0.179
      }
    }
    ```

The parts that matter are the first lines and the button:

1. `isCalledByPenLab(this)` rejects any other caller.
2. `readRequest(intent)` reads what PenLab passed (page number and size, selection, theme, and so on).
3. The button builds a `PluginResult.Items` with a text box and returns it with `setResult(RESULT_OK, PenLabScreenContract.resultIntent(this, result))`, then `finish()`. Cancelling (back or the Cancel button) places nothing.

## Step 8: build

From the repository root:

```sh
./gradlew :first-plugin:assembleDebug
```

The APK is at the standard Android Gradle location, `first-plugin/build/outputs/apk/debug/first-plugin-debug.apk`.

## Step 9: install

With `adb`:

```sh
adb install -r first-plugin/build/outputs/apk/debug/first-plugin-debug.apk
```

Or copy the APK to the device and, in PenLab, open **Settings › Plugins › Install a plugin from a file**, pick the file and confirm Android's installer. The first time, Android asks you to allow **Install unknown apps** for PenLab; allow it, go back, and the install continues.

## Step 10: switch it on

1. Open PenLab (or return to it: PenLab rescans for plugins whenever it comes to the front, and while it is open when a package is installed or replaced).
2. Open **Settings** and scroll to **Plugins**. You should see a row **My first plugin** with the line "Adds Count strokes, Hello screen · Not verified: from another developer".
3. Tap its switch. Because your APK is not signed with PenLab's own certificate it is "Not verified", so PenLab shows a one-time consent dialog titled **Switch on “My first plugin”?**. Tap **Switch on**.

!!! note "Why 'Not verified'?"
    Only plugins signed with the same certificate as PenLab start switched on. You cannot sign with the project's release key, so every plugin you publish shows as "Not verified" and the user decides. That is normal. See [security](security.md#trusted-and-not-verified).

If the row says "Cannot be used: ..." instead, the reason is the manifest problem; see the [manifest error messages](manifest.md#error-messages).

## Step 11: see it work

**The page action.** Open a notebook, write something, and select it with the lasso. In the selection bar tap **More**. A card headed **My first plugin** with a small "Plugin" tag shows **Count strokes**. Tap it: a dialog titled "Plugin result" says, for example, "3 strokes selected (142 points)".

**The screen.** In the toolbar, open **More**. In the same kind of card you find **Hello screen**. Tap it: your activity opens, showing "Page 1". Tap **Put “Hello” on the page**: it closes and a text box with your greeting appears in the middle of the visible page. Undo removes it in one step.

Uninstalling the plugin (Settings › Plugins › Details › Uninstall, or like any app) removes its entries. The text box you placed stays: it is ordinary page content.

## Make it yours

- Change what the page action does in `FirstService.onRun`; see the examples in [capabilities](capabilities.md#page-actions) for returning text boxes, real ink or a replacement picture.
- Add a capability: write it in `penlab_plugin.json`, then handle its id in `onRun` (service calls) or add an activity (screens).
- Read [data model](data-model.md) to understand millimetres, colours and what you receive.
- Read [testing](testing.md) for log tags and unit tests, and [publishing](publishing.md) before you hand your plugin to anyone.

## If something does not work

| Symptom | Likely cause |
|---|---|
| The plugin is not listed in Settings › Plugins | The service is not `exported="true"`, the action is misspelled, or the app is not installed. Switch to PenLab again to rescan. |
| "Cannot be used: no dev.penlab.plugin.manifest meta-data" | The `<meta-data>` is missing or has the wrong name. |
| "Cannot be used: needs bridge API ..." | `apiVersion` is not 2. |
| Switch is on but no entry appears | A capability was ignored (bad `selection`, `placement` or missing `label`/`id`); or another plugin with the same manifest `id` is already on, for example the unchanged sample. |
| The screen does not open or closes at once | The activity is not exported, the `activity` name does not resolve (relative names use the `applicationId`), or `isCalledByPenLab` failed. |
| "stopped working and is switched off until PenLab restarts" | The call timed out, the process died, or the answer was malformed. Look at logcat (see [testing](testing.md#log-tags)), fix it, and tap **Try again**. |
