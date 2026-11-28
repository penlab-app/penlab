# Testing and debugging

There are three levels at which you can test a plugin: plain unit tests of your logic, a call into your own service on a device, and the real thing inside PenLab. Use all three: they catch different mistakes.

## Unit-test your logic

Your plugin's valuable code (parsing a file, computing a result, building strokes) should not need Android. Put it in plain Kotlin functions and test it on the JVM.

!!! warning "`PluginCall` cannot be built in a test"
    `PluginCall`'s constructor is `internal` to the SDK, and `onRun` is `protected`, so a JVM test cannot create a call and drive your service directly. Design for it: have `onRun` read what it needs from the call and pass plain values (`List<SdkStroke>`, `ByteArray`, a `PluginRequest`) to a function you test.

```kotlin
// production code
fun describe(strokes: List<SdkStroke>): String {
  val points = strokes.sumOf { it.pointCount }
  return "${strokes.size} strokes, $points points"
}

class FirstService : PenLabPluginService() {
  override fun onRun(call: PluginCall): PluginResult = PluginResult.Text(describe(call.strokes()))
}
```

The SDK's wire code uses `org.json`, which is a stub inside `android.jar` and throws or returns nothing in a JVM test. The repository's own modules add the real implementation and tell Android's stubs to return defaults:

```kotlin
// build.gradle.kts of the module that holds your tests
android {
  testOptions { unitTests.isReturnDefaultValues = true }
}
dependencies {
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.json:json:20250517")
}
```

(These are the versions in the PenLab repository's `gradle/libs.versions.toml`.) With that you can test the encoded forms your plugin will exchange with PenLab:

```kotlin
import dev.penlab.sdk.*
import org.junit.Assert.assertEquals
import org.junit.Test

class WireTest {
  @Test fun textBoxSurvivesTheWire() {
    val encoded = ResultCodec.encode(PluginResult.Items(listOf(ResultItem.text("Hi", 0f, 0f, 50f, 10f))))
    val back = ResultCodec.decode(encoded.json) as PluginResult.Items
    assertEquals("Hi", back.items.single().text)
  }

  @Test fun anOlderPenLabIsDetected() {
    val json = PluginRequest("count", PageInfo("nb", 0, 210f, 297f, false), strokesFormat = 0).toJson()
    assertEquals(0, PluginRequest.fromJson(json).strokesFormat)
  }

  @Test fun strokesRoundTripThroughTheBinaryFormat() {
    val s = SdkStroke(floatArrayOf(1f, 2f), floatArrayOf(3f, 4f), floatArrayOf(), longArrayOf(), "PEN", 0xFF000000.toInt(), 0.4f)
    val back = StrokesBinary.decode(StrokesBinary.encode(listOf(s))).single()
    assertEquals(listOf(1f, 2f), back.xs.toList())
  }
}
```

The repository's own `WireTest`, `StrokesBinaryTest` and `CallerPolicyTest` (in `plugin-sdk/src/test`) show many more cases, including malformed input.

Things worth testing:

- an empty selection, a huge selection (thousands of strokes), strokes with empty `pressures` or `times`;
- pictures that are missing (`item.file == null`) or larger than expected;
- a file you cannot read (return `Error`, do not throw);
- an old PenLab: `strokesFormat = 0`, `itemsFormat = 0`;
- your answer's limits (8 MB picture, 1 MB custom payload, 64 MB strokes) so that you never get switched off.

## Call your own service on a device (sketch)

`PenLabPluginService` lets calls from its own UID through, so an instrumented test that runs inside your plugin's process can bind your service and call `run` itself, with no PenLab installed. This is a sketch, not part of the repository's tests, and it was not run:

```kotlin
@get:Rule val service = ServiceTestRule()

@Test fun countRuns() {
  val binder = service.bindService(Intent(ApplicationProvider.getApplicationContext(), FirstService::class.java))
  val plugin = IPenLabPlugin.Stub.asInterface(binder)
  assertEquals(PenLabBridge.API_VERSION, plugin.apiVersion())
  val request = PluginRequest("count").toJson()
  val answer = plugin.run("count", request, Bundle())        // request files go in the Bundle as ParcelFileDescriptors
  val result = ResultCodec.decode(answer.getString(PenLabBridge.KEY_RESULT)!!)
  assertTrue(result is PluginResult.Text)
}
```

To supply request files (`strokes.json`, `selection.png`), put read-only `ParcelFileDescriptor`s in the Bundle under the names listed in the [data model](data-model.md#request-files).

## Test inside PenLab

### The development loop

1. Install PenLab (a release from GitHub, or your own build, see below) on a tablet or emulator.
2. Build and install your plugin: `adb install -r app-debug.apk` (with your module's path).
3. Switch to PenLab. It rescans on resume, and also while it is open when a package is installed, replaced or removed. Open **Settings › Plugins**: opening that section rescans too.
4. Switch the plugin on (a not-verified plugin shows the consent dialog once).
5. Use the entry. Watch the log.

An update with `adb install -r` keeps the user's on/off choice and consent (they are stored per package name). The plugin's process is stopped by the install, so the next call starts fresh.

### A debug build of PenLab

```sh
./gradlew installDebug
```

builds PenLab from source and installs it on the connected device. Plugins are only called by the package `dev.penlab.app`, which a normal debug build keeps.

!!! danger "Do not use the `.fresh` copy to test plugins"
    PenLab's build accepts `-Ppenlab.idSuffix=.fresh` to install a throw-away copy beside the real app (package `dev.penlab.app.fresh`), which is handy for testing a first run without clearing data. **Plugins refuse such a copy**: `PenLabPluginService` allows only the package `dev.penlab.app`, `isCalledByPenLab` checks the same package, and the SDK's `<queries>` entry names `dev.penlab.app`. The copy will find your plugin but every call fails (`REJECTED`) and the plugin is switched off. Test with the real package name.

### Trusted during development

If you build PenLab yourself and sign both PenLab and your plugin with the same key, PenLab labels your plugin **Trusted** and switches it on by itself, which saves a click on every reinstall. The repository's build files read a signing key from a properties file; the same mechanism works for your plugin module:

```properties
# ~/.config/penlab/keystore.properties   (or point the PENLAB_KEYSTORE environment variable at another file)
storeFile=/home/you/keys/dev.jks
storePassword=...
keyAlias=penlab-dev
keyPassword=...
```

Create a key with `keytool -genkeypair -v -keystore dev.jks -alias penlab-dev -keyalg RSA -keysize 4096 -validity 10000`, and copy the `signingConfigs` block of `app/build.gradle.kts` (or `sample-plugin/build.gradle.kts`) into your module. Never commit the file or the keystore.

!!! warning "A PenLab signed with a different key does not install over another"
    Android refuses to update an app with an APK signed by a different key. To switch a device to your own build you must uninstall the existing PenLab first. PenLab keeps notebooks in `Documents/PenLab`, outside the app's private storage, but back up anything important first.

### Log tags

Filter the log with `adb logcat -s <tags>`. The tags PenLab uses for plugins are:

| Tag | What it logs |
|---|---|
| `PluginScanner` | A manifest that could not be read (warning, with the package). |
| `ExternalPlugins` | The scan itself failed (error). |
| `ExternalPluginIcons` | An icon drawable that could not be loaded (warning, package and name). |
| `PluginRegistry` | **"Plugin <id> switched off"** with the cause (error). Also I/O failures and out-of-memory while handling a plugin result (warning). |
| `PluginTransport` | Unbinding problems (warning). |
| `PluginItems` | "Dropped an unusable picture from a plugin" (warning). |
| `Plugins` | A screen that could not be prepared or opened (error), and a media start activity that fell back to the binder. |
| `Import` | Importer failures ("Could not import <file>"). |

```sh
adb logcat -s PluginRegistry PluginTransport PluginScanner ExternalPlugins ExternalPluginIcons PluginItems Plugins Import
```

For a crash in your own plugin, filter on your process: `adb logcat --pid=$(adb shell pidof -s dev.example.penlab.first)`.

The cause of a switch-off is the exception's message, in the form `Plugin name: KIND: detail`, for example `My first plugin: TIMEOUT: no answer within 60 s`. The kinds are `TIMEOUT`, `DIED`, `UNAVAILABLE`, `API_MISMATCH`, `REJECTED` and `PLUGIN_ERROR`; a malformed answer shows as a `WireFormatException` message. See the [bridge](bridge.md#what-happens-when-something-goes-wrong).

`PenLabPluginService` converts an exception from `onRun` into an error message **without logging it**, so log it yourself:

```kotlin
override fun onRun(call: PluginCall): PluginResult =
  try {
    handle(call)
  } catch (e: Exception) {
    Log.e("MyPlugin", "capability ${call.capabilityId} failed", e)
    PluginResult.Error("Something went wrong.")
  }
```

## Common failures

| What you see in Settings › Plugins or the app | Cause | Fix |
|---|---|---|
| The plugin is not listed | Service not exported, wrong action, or not installed. | Check the `<service>`; switch back to PenLab to rescan. |
| "Cannot be used: no dev.penlab.plugin.manifest meta-data" | Missing or misnamed `<meta-data>`. | Fix the name and resource. |
| "Cannot be used: the manifest is not valid JSON" | JSON syntax error. | Validate the file (no comments, no trailing commas). |
| "Cannot be used: needs bridge API N, this PenLab speaks 2" | Wrong `apiVersion`. | Use 2, or update PenLab. |
| Listed, switch is off and cannot be turned on | It is "Not verified" and you have not accepted the consent dialog, or the row shows a "Cannot be used" problem. | Tap the switch and accept; fix the manifest. |
| Switch on, no menu entry | Capability ignored (invalid fields), or its id collides with another plugin's. | Compare with the [manifest checklist](manifest.md#checklist). |
| The entry is in one menu but not in the one you expected | `selection` (page actions) and `placement` (screens) decide the menu. | See [where entries appear](capabilities.md#where-entries-appear). |
| "Stopped working: off until PenLab restarts" after a long action | Timeout (60 s for actions, 180 s for importers). | Do less in one call, or move the work into a screen; implement `onCancel`. |
| Same, immediately | Your process died, or the answer was malformed. | Read `PluginRegistry` and your own log. |
| Same, with `REJECTED` in the log | A `SecurityException` from your service: the caller was not `dev.penlab.app` (for example the `.fresh` copy), or `requireSameSignature` is on and signatures differ. | Test with the real package; check `requireSameSignature`. |
| Same, with `API_MISMATCH` | The service's `apiVersion()` answered something other than 2: a mismatched SDK copy. | Rebuild with the SDK of the PenLab you target. |
| Plugin ran but nothing was placed | Empty result lists; picture could not be decoded (see `PluginItems` log); `strokesFormat` was 0 (old PenLab ignores strokes). | Check the log; check `strokesFormat`. |
| "“Name”: message" | You returned `PluginResult.Error`, or `onRun` threw. | That is your own message. |
| A screen opens and closes at once | `isCalledByPenLab` false, or an exception in `onCreate`. | Check the activity is started by PenLab and look at your log. |
| An icon is missing | Invalid name (needs lower case and underscores), or stripped by resource shrinking. | See [icons](manifest.md#icons). |
| After a crash you fixed the bug | The plugin stays off until PenLab restarts. | Tap **Try again** in Settings, or restart PenLab. |

When a switch-off was only a bug you have since fixed, **Try again** gives the plugin another go without losing the user's saved on/off choice.

## Checklist before you share

- [ ] Works on a fresh install: switch on, consent, use, undo.
- [ ] Works with an empty selection where `selection` is `any` or `none`.
- [ ] Never throws out of `onRun` for bad input.
- [ ] Finishes well under the timeout on a large selection.
- [ ] `onCancel` stops long work.
- [ ] No private data in logs.
- [ ] Release build checked (resource shrinking, icon, activity names).
