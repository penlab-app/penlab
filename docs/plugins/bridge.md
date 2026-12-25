# The bridge: how PenLab and your plugin talk

This page describes the inter-process contract in detail: discovery, the bound service, timeouts, files, what PenLab does with your answer, and what happens when something goes wrong. If you only want to build a plugin, the [quickstart](quickstart.md) is enough; come here when you need to know exactly what PenLab does.

## Overview

```text
  PenLab (dev.penlab.app)                          Your plugin app
  -----------------------                          ---------------
  1  scan: queryIntentServices("dev.penlab.PLUGIN")  ----> exported <service> + meta-data
  2  read res/raw/penlab_plugin.json  (ManifestParser)
  3  Settings > Plugins: user switches it on (consent)
  4  menus show your capabilities

  5  user taps an entry
     |
     +-- pageAction / importer / media call -----> bindService(explicit component)
     |      IPenLabPlugin.apiVersion()   ------->  PenLabPluginService
     |      IPenLabPlugin.run(id, json, files) -->   verifyCaller()
     |                                               onRun(PluginCall)  --> PluginResult
     |      <----- Bundle { "result": json, files } 
     |      unbindService
     |
     +-- screen --------------------------------> startActivityForResult(your activity)
            extras + granted content URIs            PenLabScreenContract.readRequest()
            <------ setResult(RESULT_OK, resultIntent(...))   (result JSON + granted URIs)

  6  ResultMapper turns the answer into PenLab's own types
  7  the page changes (one undo step), or a message / dialog appears
```

There are two ways in, and a plugin may use both:

- **Service calls** (`pageAction`, `importer`, `media`): PenLab binds your service, calls `run`, and unbinds. No user interface of yours is involved.
- **Screens** (`screen`): PenLab opens an activity of yours. You build any interface you like; when the user is done you hand a result back.

## Discovery

`PluginScanner.scan()` looks for plugins:

1. `PackageManager.queryIntentServices(Intent("dev.penlab.PLUGIN"), GET_META_DATA)`.
2. It keeps services that are `exported` and do not belong to PenLab itself.
3. For each, it compares PenLab's signing certificate with the plugin's (`checkSignatures`). A match means the plugin is **Trusted**.
4. It reads the raw resource named by the `dev.penlab.plugin.manifest` meta-data (at most 256 KB) and parses it with `ManifestParser`. A failure becomes the "Cannot be used" reason (see the [manifest reference](manifest.md#error-messages)).
5. It loads each capability's icon from your package.
6. The result is sorted by package name.

**Package visibility.** Android 11 and later hide other apps from an app unless they are declared. PenLab's own manifest declares

```xml
<queries>
    <intent><action android:name="dev.penlab.PLUGIN" /></intent>
</queries>
```

so it sees exactly the apps that offer a plugin service and nothing else. The SDK's manifest adds `<queries><package android:name="dev.penlab.app" /></queries>` to your app automatically (it merges in), so that your service can check who is calling it. You do not write either yourself.

**When PenLab rescans.** On every resume of PenLab's main screen, when Settings › Plugins opens, after "Try again", and while PenLab is on screen when a package is installed, replaced or removed (a receiver registered at run time; Android has blocked such manifest receivers since version 8). After you install or update your plugin, switching to PenLab is enough.

## The user's choice

PenLab keeps two things per **package name** in a private preferences file: whether the plugin is switched on, and what the user accepted in the consent dialog (the plugin's sensitive reach and signing certificate then; gaining reach or a new certificate asks again, see [security](security.md#the-consent-dialog)).

| Plugin | Starting state | First switch-on |
|---|---|---|
| Trusted (same certificate as PenLab) | on | no dialog |
| Not verified | off | consent dialog, once per package (again if it gains sensitive reach or another certificate) |

Switching off never asks. Only plugins that are on are given to the registry; a plugin that is off contributes nothing to any menu and receives no calls. See [security](security.md) for the dialog's text.

## Service calls

### The interface

`IPenLabPlugin` (AIDL, `plugin-sdk/src/main/aidl/dev/penlab/sdk/IPenLabPlugin.aidl`):

```aidl
interface IPenLabPlugin {
  int apiVersion();
  Bundle run(String capabilityId, String requestJson, in Bundle files);
  void cancel(String capabilityId);
}
```

- `apiVersion()` returns the bridge version the plugin speaks. PenLab refuses a plugin that answers anything but 2.
- `run` executes one capability. `requestJson` is a `PluginRequest` (see the [data model](data-model.md#request)). `files` maps request file names to `ParcelFileDescriptor`s that PenLab opened for you. The returned Bundle holds the result JSON under the key `"result"` (`PenLabBridge.KEY_RESULT`) and any result files by name, as `ParcelFileDescriptor`s.
- `cancel` tells you PenLab stopped waiting.

You do not implement this yourself: extend `PenLabPluginService`.

### `PenLabPluginService`

```kotlin
abstract class PenLabPluginService : Service() {
  protected abstract fun onRun(call: PluginCall): PluginResult
  protected open fun onCancel(capabilityId: String) {}
  protected open val requireSameSignature: Boolean get() = false
}
```

What the base class does for you, in order, on every `run`:

1. **Checks the caller** (see below). A caller that is not PenLab gets a `SecurityException`.
2. Decodes the request (`PluginRequest.fromJson`) into a `PluginCall`.
3. Calls your `onRun`. If it throws an `Exception`, the base class turns it into `PluginResult.Error(message)`. This is **not** logged and the plugin is not switched off: PenLab shows the message. Log inside your code if you need a stack trace.
4. Encodes the result with `ResultCodec.encode`. Bytes are written to a temporary file under your `cacheDir/penlab-out`, opened as a descriptor and deleted at once (the descriptor keeps the data alive); on-disk files are opened as they are.

`onBind` is `final`: the base class returns its binder.

**Threads.** Each call arrives on a binder thread, one thread per call, possibly several at once. `onRun` may block for a long time; there is no need to hand off to another thread. Do not assume calls arrive one at a time, and do not touch the main thread's state without synchronising.

**Lifetime.** PenLab binds with `BIND_AUTO_CREATE` for one call and unbinds when it is done. Android may then destroy your service, and your process, at any time. Keep no state in memory between calls.

**`PluginCall`** gives you the request and the files:

| Member | Returns |
|---|---|
| `capabilityId` | The id the user triggered. |
| `request` | The `PluginRequest` (`page`, `selection`, `source`, `strokesFormat`, `itemsFormat`, `media`). |
| `strokes()` | `List<SdkStroke>` of the selection (empty if none). |
| `selectionImage()` | PNG bytes of the selection, or null. |
| `selectionItems` | `List<SelectionItem>` (empty from an older PenLab). |
| `itemBytes(item, maxBytes)` / `itemInputStream(item)` | The original picture of a selected photo. |
| `source()` | An importer's input stream, or null. |
| `readBytes(name)` / `inputStream(name)` | Any request file by name. |
| `mediaCommand`, `mediaSeekRef`, ... | Media calls only, see [media](media.md). |

### Who may call: `CallerPolicy`

```kotlin
object CallerPolicy {
  fun isAllowed(
    callerPackages: List<String>,
    requireSameSignature: Boolean,
    signaturesMatch: () -> Boolean,
    hostPackage: String = PenLabBridge.HOST_PACKAGE,   // "dev.penlab.app"
  ): Boolean
}
```

The caller is allowed when one of the packages of the calling UID is `dev.penlab.app`, and, if you override `requireSameSignature` to `true`, the caller's certificate also equals yours. A call made inside your own app (same UID) is let through without a check, which is what makes in-app tests possible. See [security](security.md#who-may-call-whom).

### Timeouts and the call sequence

`BoundServiceTransport` makes each call. One deadline covers the whole thing, **binding included**:

| Capability | Deadline |
|---|---|
| `pageAction` | 60 seconds (`PluginTimeouts.ACTION_MS`) |
| `importer` | 180 seconds (`IMPORT_MS`) |
| `media:command`, `media:seek` | 10 seconds (`MEDIA_MS`) |
| `penlab:work-result` (work a screen handed over) | 5 minutes (`WORK_MS`) |

```text
 PenLab worker                      pool thread                    plugin service
 -------------                      -----------                    --------------
 bindService(explicit, BIND_AUTO_CREATE)
 wait until connected  ----------------------------------------->  onBind -> binder
 submit remote(...)   ---------->   apiVersion()  -------------->  2
                                    run(id, json, files) ------->  verifyCaller
                                                                   onRun(...)
 task.get(remaining time)           <------ Bundle("result", files)
 unbindService
 -> TransportOutcome.Ok(json, files)
```

If the time runs out, PenLab:

1. cancels its own task,
2. calls `cancel(capabilityId)` on you (best effort, on another thread),
3. unbinds,
4. reports a `TIMEOUT`.

PenLab cannot interrupt your code. After a timeout, your `onRun` may still be running; override `onCancel` to stop it. The `cancel` call may arrive while `onRun` is still executing, on a different binder thread.

Only the media capabilities are bound with `BIND_INCLUDE_CAPABILITIES`; other plugins do not inherit PenLab's capabilities.

### Cancelling from the UI

While a page action runs, PenLab shows "Running “Label”…" with a **Cancel** action. Cancel stops waiting, calls `cancel(capabilityId)` on you and unbinds. It leaves your plugin switched on. For long jobs, show your own progress in a [screen](capabilities.md#screens), or let PenLab show it ([Handing long work to PenLab](#handing-long-work-to-penlab)).

PenLab runs one page action or screen at a time; other taps are ignored while one is running. Importers run per file and are not cancellable from the UI.

## Files

Files never go through the JSON.

- **PenLab to you (service calls):** `ParcelFileDescriptor`s in the `files` Bundle, opened read-only. Read them with the `PluginCall` helpers. There are no content URIs between the apps for service calls.
- **You to PenLab (service calls):** `ParcelFileDescriptor`s in the returned Bundle. The SDK creates them from `ResultFile.Bytes` or `ResultFile.OnDisk` (see `PluginFiles.toBundle`).
- **Screens:** content URIs with a one-time read grant, in both directions (see [Screens](#screens)).

The scratch folder PenLab writes request files to (`cache/plugin-io/<uuid>/`) is deleted when the call ends, and leftovers older than an hour are removed at the next scan.

Android limits a single binder transaction to about 1 MB for everything in it. File contents travel as descriptors and do not count, but the JSON does: a very long `Text` result or a huge `message` is sent inline. PenLab sets no limit of its own. Keep text short, and put large data in a picture or strokes file.

## What PenLab does with your answer

`ResultMapper` converts the decoded `PluginResult` and checks it. The registry then decides what the user sees.

| You return | PenLab does |
|---|---|
| `Items` | Reads each item's file, applies the [limits](data-model.md#limits-at-a-glance), makes real image and text items, converts strokes into ink and places everything as **one undo step**. |
| `Text` | Dialog "Plugin result" with your text. |
| `Message` | A short message. |
| `None` | Nothing. |
| `Error` | The message "“Plugin name”: message". The plugin stays on. |
| `Rename` | Renames the open notebook with the cleaned title. |
| `Notebook` from a page action or screen | Malformed: the plugin is switched off. |
| `Items`, `Text`, ... from an importer | Malformed: switched off. (`Error` or `None` mean "could not read this file".) |

### Where the result lands

- **Nothing selected** when the action ran: everything is placed as one group centred on the part of the page visible on screen. If the group is bigger than 65 % of the visible width or height, it is scaled down uniformly to fit. It is never scaled up.
- **Something selected:** the items and strokes go where their millimetres say. If the result's biggest dimension is over 1.35 times the selection's, it is scaled down uniformly towards 1.15 times the selection's size, but not below 40 mm, so a small selection still yields a readable result.
- Scaling shrinks positions, stroke widths (never below 0.2 mm, or the original if thinner) and text size (never below 2.8 mm). Items whose box is 0 x 0 do not count towards the bounds.
- `replaces` swaps items in place, see [data model](data-model.md#replaces).

### The result is a preview you can keep

A result that is **something new to place** lands as a **preview**: one made with nothing selected, or one the plugin marks as a new version of the selection (`replacesSelection = true` on `PluginResult.Items`, for example the selected equation typeset or the selected sketch redrawn). The new items and strokes become the selection, with the usual handles, so they can be dragged, resized or turned at once. Two round buttons sit on the selection box, and the selection bar waits until the choice is made:

- **Tick** (bottom-right corner, in the accent colour): keep the result. It stays selected.
- **Cross** (top-right corner): discard it. The placement and any moves made on the result are undone, and the page is as it was before.
- **Replace handwriting** (a switch beside the tick, only for a `replacesSelection` result made from selected handwriting, off by default): with it on, the tick keeps the result and also removes the handwriting it was made from, as one more undo step. Undo brings the handwriting back.

A result made from a selection **without** `replacesSelection` (marks on a puzzle, a note beside the work) is placed where the plugin put it, as one undo step, with no preview, and the selection stays as it was, so the next action on the same selection needs no new lasso. `replacesSelection` is false by default, and older PenLabs ignore it.

The preview ends, and the result is kept as it is, as soon as anything else happens: letting go of the selection, writing or erasing, changing tool, undo or redo, opening another notebook. Moving or resizing the result does not end it. Discard never undoes anything that is not part of the preview: if the page has changed since, it only removes the buttons. The preview is not saved; closing the notebook keeps the result.

The handwriting to replace is the strokes (not photos or text boxes) that were selected when the action started, even if the selection changed while the plugin worked.

An importer's notebook is created as is, with no scaling.

### Placing is not on the ink path

No plugin code ever runs while the pen is down. Calls happen after a tap on a menu entry, on worker threads, and the result is placed on the main thread afterwards.

## What happens when something goes wrong

PenLab separates "the plugin said it could not" (a normal answer) from "the plugin misbehaved" (a crash). A misbehaving plugin is **switched off until PenLab restarts**, with one message: "“Name” stopped working and is switched off until PenLab restarts." Settings shows the plugin with its switch off and a **Try again** button.

| Event | Failure kind (in the log) | Switched off? | User sees |
|---|---|---|---|
| You return `PluginResult.Error` | none | No | "“Name”: message" |
| `onRun` throws an `Exception` | none (SDK converts it to `Error`) | No | "“Name”: message" |
| No answer in time | `TIMEOUT` | Yes | Switched-off message |
| Service never connects in time | `TIMEOUT` | Yes | Switched-off message |
| Process dies or binder breaks during the call | `DIED` | Yes | Switched-off message |
| Service cannot be bound (not installed, not exported) | `UNAVAILABLE` | Yes | Switched-off message |
| `apiVersion()` is not 2 | `API_MISMATCH` | Yes | Switched-off message |
| `SecurityException` from your service (caller refused) | `REJECTED` | Yes | Switched-off message |
| Any other failure while calling `run` (an exception type not listed above) | `PLUGIN_ERROR` | Yes | Switched-off message |
| Result has no `result` entry | `PLUGIN_ERROR` | Yes | Switched-off message |
| Result JSON malformed, unknown `type`, picture or strokes file missing or too large, bad strokes file, wrong result type for the capability | `WireFormatException` | Yes | Switched-off message |
| User taps Cancel | none | No | "Cancelled “Label”." |
| PenLab's own `IOException` (full storage, unreadable file) | none | No | "“Label” could not finish." |
| PenLab runs out of memory handling your result | none | No | "“Label” could not finish." |
| PenLab could not prepare a screen's files | none | No | "“Label” could not be opened." |
| PenLab could not start your screen's activity (not installed, refuses to open) | none | Yes | Switched-off message |
| An importer cannot read the file | none | No | "“file” could not be read by the X importer." |

"Switched off" lasts for the session: PenLab remembers it in memory only, and the user's saved on/off choice is untouched. **Try again** clears the flag and rescans; a plugin that fails again is switched off again with a new message. The `kind` is written to the log (`PluginRegistry`, error level, "Plugin <id> switched off") and is not shown in the interface.

!!! tip "Prefer `PluginResult.Error` for expected failures"
    Anything you can foresee (bad input, no network, unsupported selection) should be an `Error` with a helpful message. That keeps your plugin on. Switch-off is the penalty for protocol violations and hangs.

## Screens

A `screen` capability is an activity of yours. PenLab starts it with `startActivityForResult`, so your activity can see who called it.

```text
 PenLab                                                  Your activity
 ------                                                  -------------
 stage files in cache/plugin-io/<uuid>/
 build Intent(component = yours) + extras + ClipData
 grant read on PenLab FileProvider URIs
 startActivityForResult  ------------------------------>  onCreate
                                                          isCalledByPenLab(this)   (else finish())
                                                          readRequest(intent) -> ScreenRequest
                                                          ... user interface ...
                                  <---- setResult(RESULT_OK, resultIntent(this, result)); finish()
 read EXTRA_RESULT_JSON + EXTRA_RESULT_FILES
 follow only URIs of a provider your package owns
 ResultMapper -> one undo step
 delete the scratch folder
```

Pressing back, or any result other than `RESULT_OK`, places nothing.

### What the activity receives

Read everything with `PenLabScreenContract.readRequest(intent)`, which returns a `ScreenRequest`. It throws `IllegalArgumentException` if the intent is not a PenLab launch.

| `ScreenRequest` field | Extra (`PenLabScreenContract.`) | Meaning |
|---|---|---|
| `capabilityId` | `EXTRA_CAPABILITY_ID` | Your capability `id`. |
| `notebookId` | `EXTRA_NOTEBOOK_ID` | The open notebook. |
| `pageIndex` | `EXTRA_PAGE_INDEX` | 0-based. |
| `pageWidthMm`, `pageHeightMm` | `EXTRA_PAGE_WIDTH_MM`, `EXTRA_PAGE_HEIGHT_MM` | The page, in millimetres. |
| `darkPage` | `EXTRA_DARK_PAGE` | The notebook's paper is dark. |
| `selectionImage` | `EXTRA_SELECTION_IMAGE` | Uri of the selection PNG; null when nothing is selected. `openSelectionImage(context)` opens it. |
| `selectionStrokes` | `EXTRA_SELECTION_STROKES` | Uri of the strokes JSON. `selectionStrokes(context)` decodes it. |
| `selectionBoundsMm` | `EXTRA_SELECTION_BOUNDS_MM` | `float[4]` left, top, right, bottom; with a selection only. |
| `notebookTitle`, `notebookFolder` | `EXTRA_NOTEBOOK_TITLE`, `EXTRA_NOTEBOOK_FOLDER` | The notebook's title and folder (`""` for none). |
| `pageImage` | `EXTRA_PAGE_IMAGE` | Uri of the page as a JPEG; only with the `page` input. |
| `notebookImages`, `notebookPages` | `EXTRA_NOTEBOOK_IMAGES`, `EXTRA_NOTEBOOK_PAGES` | Uris of the written pages as JPEGs and their 1-based page numbers; only with the `notebook` input. |
| `selectionItemsJson`, `selectionItemFiles` | `EXTRA_SELECTION_ITEMS`, `EXTRA_SELECTION_ITEM_FILES` | The selected items as JSON and their picture Uris; only with the `items` input. Decode the JSON with `PluginRequest.readSelectionItemsJson`. |
| `hostFeatures` | `EXTRA_HOST_FEATURES` | What this PenLab does for screens: `screen-inputs`, `rename`, `open-target`, `folder-menu`, `background-work`, `plugin-status`, `page-capture`. Empty from an older PenLab. |
| `folderRoot` | `EXTRA_FOLDER_ROOT` | The locked root folder containing `notebookFolder` when there is one, otherwise `notebookFolder` itself. |
| `folderNotebooksJson` | `EXTRA_FOLDER_NOTEBOOKS` | Read-only JSON array of `{"id","title","folder","pageCount","modified"}` for notebooks under `folderRoot`; only with the `folderNotebooks` input. |

Theme values (`PenLabScreenContract.theme(intent)` returns a `ScreenTheme`):

| `ScreenTheme` field | Extra | Meaning |
|---|---|---|
| `darkUi` | `EXTRA_THEME_DARK_UI` | PenLab's interface is dark. |
| `accentArgb` | `EXTRA_THEME_ACCENT` | The accent colour, opaque ARGB. |
| `darkPaper` | `EXTRA_THEME_DARK_PAPER` | The open notebook's paper is dark (a separate setting from `darkUi`). |

Without theme extras you get `ScreenTheme.DEFAULT` (light, blue accent). Values are those at launch time; you are not told if the user changes theme while your screen is open.

All Uris are PenLab content URIs (`<PenLab package>.files` FileProvider) granted for reading through the intent's `ClipData`. They are valid while your activity is running; the files are deleted when PenLab has read your answer.

### Screen inputs

Rendering is not free, so the extras that need a rendering are only prepared when your capability asks for them with `"inputs": [...]`:

| Input | Constant | Extras | What |
|---|---|---|---|
| `page` | `PenLabBridge.INPUT_PAGE` | `EXTRA_PAGE_IMAGE` | The current page, 1400 px wide (`PAGE_IMAGE_WIDTH_PX`), JPEG quality 90, in paper colours on white paper with any PDF slide under it. On an endless canvas, what is on screen. |
| `notebook` | `INPUT_NOTEBOOK` | `EXTRA_NOTEBOOK_IMAGES`, `EXTRA_NOTEBOOK_PAGES` | The notebook's written pages (ink, photo, text or PDF slide; blank pages are skipped), at most 60 (`MAX_NOTEBOOK_PAGES`), 900 px wide (`NOTEBOOK_PAGE_WIDTH_PX`), JPEG. Use the page numbers: because blank pages are skipped, the list position is not the page number. An endless canvas gives one picture. |
| `items` | `INPUT_ITEMS` | `EXTRA_SELECTION_ITEMS`, `EXTRA_SELECTION_ITEM_FILES` | The selected items with their original pictures (same limits as for page actions), and `replaces` then works for those ids. |
| `folderNotebooks` | `INPUT_FOLDER_NOTEBOOKS` | `EXTRA_FOLDER_ROOT`, `EXTRA_FOLDER_NOTEBOOKS` | Read-only metadata (`id`, `title`, `folder`, `pageCount`, `modified`) of notebooks under `folderRoot`. Never includes ink, text, or images. |

Put each input on the capability that needs it: a `notebook` input costs up to 60 renderings at every open, so give it to a dedicated entry, not to a panel that is opened all the time.

The selection extras (`EXTRA_SELECTION_IMAGE`, `EXTRA_SELECTION_STROKES`, `EXTRA_SELECTION_BOUNDS_MM`) need no input: they are present whenever something is selected.

### Answering

```kotlin
val result = PluginResult.Items(listOf(ResultItem.text("Hello", 0f, 0f, 60f, 15f)))
setResult(RESULT_OK, PenLabScreenContract.resultIntent(this, result))
finish()
```

`resultIntent` encodes the result, copies any result files into your `cache/penlab-results` folder (older files, more than an hour old, are removed), and returns an Intent with:

- `EXTRA_RESULT_JSON`: the result JSON,
- `EXTRA_RESULT_FILES`: a Bundle of file name to content Uri, served by `PenLabResultProvider` with a read grant through `ClipData` and `FLAG_GRANT_READ_URI_PERMISSION`.

`PenLabResultProvider` is declared by the SDK's manifest (not exported, `grantUriPermissions`, authority `<your applicationId>.penlab-results`), so you add nothing. It is read-only, serves only files directly inside `cache/penlab-results` and refuses any path that would leave it.

PenLab follows only URIs whose content provider belongs to **your** package (`ScreenLaunch.read`): it cannot be tricked into reading someone else's data through your answer.

A screen's answer is mapped exactly like a page action's (including `Text`, `Message`, `Error`, `Rename`). A `Notebook` answer is malformed. A screen's `strokes` and `items` land where their millimetres say, and are scaled if too large (see [Where the result lands](#where-the-result-lands)).

### Handing long work to PenLab

While your screen is open it is the top activity of PenLab's task, so Android gives the keyboard to none of PenLab's text boxes until it closes. For work that takes a while and ends in something to place (a drawing, a picture), let PenLab wait for it instead:

1. Check `PenLabBridge.FEATURE_BACKGROUND_WORK` (`"background-work"`) in `hostFeatures`. PenLab leaves it out while it already waits for another screen's work (one at a time); keep your screen open then.
2. Read everything you need from the screen's inputs **first**: the URI grants end when the screen closes.
3. Start the work in your process, then answer with a task id and a short label, and finish:

```kotlin
setResult(RESULT_OK, PenLabScreenContract.workingIntent(taskId, "Drawing the diagram"))
finish()
```

4. PenLab shows a pill with your label, a timer and a stop button, and calls your service's `run` with `PenLabBridge.CAP_WORK_RESULT` (`"penlab:work-result"`). `PluginCall.workTask` is your task id. Block until the work is done and return its result (`Items`, `Error`, ...); PenLab waits up to five minutes. The bound call also keeps your process alive meanwhile.
5. PenLab places the result exactly as if the screen had returned it (an `Items` result lands as the usual preview). If the user closed the notebook meanwhile, nothing is placed anywhere else; they are told.
6. The pill's stop calls `cancel("penlab:work-result")` on your service: end the work in `onCancel`. A result that arrives later is dropped.

The task id is at most 64 characters and the label at most 60 (`WorkingResult.MAX_TASK`, `MAX_LABEL`); a working result with blank or longer fields, or one sent to a PenLab that did not offer the feature, counts as a failed answer.

### Checking the caller

An exported activity can be started by any app. Start every screen with:

```kotlin
if (!PenLabScreenContract.isCalledByPenLab(this)) { finish(); return }
```

`isCalledByPenLab` is true when `callingActivity.packageName` is `dev.penlab.app`. It needs the activity to have been started *for a result*, which PenLab does. Anyone else, or an activity started with a plain `startActivity`, gets false.

### Layout notes

Target SDK 35 and later draw edge to edge: pad your content with the system-bar insets. The sample's `HelloActivity` does this and also sets the status-bar icon colour from `ScreenTheme.darkUi`.

## Showing an ongoing state

Some plugins do something that lasts while the user writes: a recording, a long upload. The user should see at a glance that it is going on and stop it with one tap, without opening a menu or the notification shade. A plugin can show such a state as a **status chip** in PenLab's top bar, next to the file name:

```text
 [ <  Lecture 5  ... ]  [ (o) 12:34  [pause] [stop] | [gear] ]        [ search  - 100% +  full screen ]
                          '- time -'  '- your buttons -'  '- your settings screen
```

- a dot (red for something `live`, such as a recording; a quieter accent dot otherwise; grey while paused),
- a running timer, or your label when there is no timer, with "paused" after it while paused,
- up to three buttons of yours (pause, resume, stop, or your own words),
- a gear that opens your settings screen, if your manifest names one ([`settings`](manifest.md#settings)).

A tap on the dot and time opens one of your screens (`open`), for example full controls.

### Sending the state

Use `PenLabStatusClient`. Send a new `PluginStatus` whenever the state **changes** (started, paused, resumed); PenLab runs the clock itself, so never send one per second. Clear it when it is over.

```kotlin
val status = PenLabStatusClient(applicationContext, "dev.example.penlab.recorder") // your manifest id

fun publish(recordedMs: Long, paused: Boolean) =
  status.show(
    PluginStatus(
      label = "Recording",
      elapsedMs = recordedMs,                                  // the timer's value now...
      atElapsedRealtimeMs = SystemClock.elapsedRealtime(),     // ...measured at this moment
      paused = paused,
      actions = listOf(
        if (paused) StatusAction("resume", "Resume", PluginStatus.ICON_RESUME) else StatusAction("pause", "Pause", PluginStatus.ICON_PAUSE),
        StatusAction("stop", "Stop and save", PluginStatus.ICON_STOP),
      ),
      open = "controls",                                       // one of your screen ids, or null
    )
  )

status.clear() // when it ends
```

Send it from the place where the state really changes (your service), not from the button handlers: then a pause from your notification updates the chip too.

| `PluginStatus` field | Default | Meaning |
|---|---|---|
| `label` | required | What is going on, at most 40 characters (`MAX_LABEL`). Shown when there is no timer; always read out by screen readers. |
| `elapsedMs`, `atElapsedRealtimeMs` | no timer | The timer's value and when it was measured, on `SystemClock.elapsedRealtime()` (the clock both apps share). |
| `paused` | `false` | The timer stands still and the chip says "paused". |
| `live` | `true` | Red dot. Use `false` for work that is not recording or sending anything. |
| `actions` | none | At most three (`MAX_ACTIONS`) `StatusAction(id, label, icon)`. `icon` is `ICON_PAUSE`, `ICON_RESUME` or `ICON_STOP`; any other value (or none) shows `label` as text. |
| `open` | none | The `id` of one of your `screen` capabilities, opened by a tap on the time. |

### When a button is tapped

PenLab calls your service's `run` with `PenLabBridge.CAP_STATUS_ACTION` (`"penlab:status-action"`); `PluginCall.statusAction` is the button's `id`. Do the action and answer at once with `PluginResult.None` (or `Error` / `Message` text for PenLab to show), then send the new status. The call has the same 10 second limit as the media controls. A slow or failed answer only shows a message: it does **not** switch your plugin off, so a recording is never cut short by a missed tap.

```kotlin
override fun onRun(call: PluginCall): PluginResult =
  when (call.statusAction) {
    "pause" -> { recorder.pause(); PluginResult.None }
    "stop" -> { recorder.stop(); PluginResult.None }
    else -> PluginResult.Error("Nothing to do for ${call.capabilityId}.")
  }
```

### What PenLab guarantees

- **Only switched-on plugins.** PenLab's exported service `dev.penlab.app/.plugins.host.PluginStatusService` (`PenLabBridge.HOST_STATUS_SERVICE`, AIDL `IPenLabStatusHost`) takes statuses only from apps that declare a `dev.penlab.PLUGIN` service, and shows one only while the plugin whose `id` it names is on and belongs to the calling app. Switch the plugin off and its chip goes; switch it on again while it still runs and the chip is back.
- **No stale chips.** Every call carries a binder object of your process; PenLab watches it and removes your chip when your process dies. If PenLab's process restarts, `PenLabStatusClient` sends your last status again by itself.
- **One per plugin, two at a time.** A plugin has one status (a new one replaces it). PenLab shows at most two chips, oldest first; a third waits until one ends.
- **Where it shows.** On the note screen, in normal and full screen. In Present mode only while the user shows the tools with the pencil button: a screen recording or the projector would otherwise show it to the class. Not on the library screen. Keep a notification as well: it is the control when PenLab is not in front.
- **Calls never block you.** `setStatus` and `clearStatus` are `oneway`. With no PenLab installed, or a PenLab older than this feature (it has no status service, so the bind fails), every call does nothing.

`PenLabStatusClient` keeps PenLab bound while a status is shown (from `show` until `clear`), like `PenLabHostClient` does for media.

## Recording the page

A screen recorder that films the whole screen also films PenLab's toolbar, its own status chip and every notification. With **page capture**, PenLab draws only the page into a Surface you hand over, typically your video encoder's input Surface: the paper and its ruling, PDF pages, pictures and text boxes, the committed ink, the line being written and the laser. All of PenLab's tools stay usable meanwhile, and Android's screen-capture dialog is not needed because nothing of the screen is captured.

```text
  your encoder's input Surface  --start(surface, w, h)-->  PenLab draws the page into it, fitted to w x h
                                <--------------------------  (frames whenever the page changes; none while it is still)
```

### Asking for it

1. Declare a [`pageCapture`](manifest.md#pagecapture) capability in your manifest. The user is told about it in the consent dialog and under Details in Settings.
2. **Before** you commit to page capture (for a recorder: before you skip Android's capture dialog), ask with `PenLabPageCaptureClient.probe` from your activity. It answers on the main thread with a `PAGE_CAPTURE_*` code; anything but `PAGE_CAPTURE_OK` means: record some other way while your activity is still visible.
3. In your service, off the main thread: `connect`, then `start(surface, width, height)`, and `release()` when the recording ends.

```kotlin
// Activity (main thread)
PenLabPageCaptureClient.probe(this, "dev.example.penlab.recorder", 1500) { code ->
  if (code == PenLabBridge.PAGE_CAPTURE_OK) startPageRecording()
  else { toast(PenLabPageCaptureClient.describe(code)); startScreenRecording() }
}

// Service (worker thread)
val capture = PenLabPageCaptureClient(applicationContext, "dev.example.penlab.recorder")
capture.onLost = { code -> stopRecording("PenLab stopped drawing the page") }
check(capture.connect(2000))
val code = capture.start(encoderInputSurface, 1728, 1080)
...
capture.release()
```

| `PenLabBridge` code | Value | Meaning |
|---|---|---|
| `PAGE_CAPTURE_OK` | 0 | Allowed (check) or drawing (start). |
| `PAGE_CAPTURE_NOT_A_PLUGIN` | 1 | Your app is not a plugin PenLab finds, or its manifest `id` is not the one you sent. |
| `PAGE_CAPTURE_SWITCHED_OFF` | 2 | The user has your plugin switched off. |
| `PAGE_CAPTURE_NOT_DECLARED` | 3 | Your manifest has no `pageCapture` capability. |
| `PAGE_CAPTURE_BUSY` | 4 | Another app is capturing the page. |
| `PAGE_CAPTURE_BAD_REQUEST` | 5 | No Surface, or a side outside 16..8192 pixels. |
| `PAGE_CAPTURE_NO_SCREEN` | 6 | PenLab's screen is not open (for example, a quick-settings tile used in another app). |
| `PAGE_CAPTURE_UNAVAILABLE` | -1 | Set by the client: no PenLab, an older PenLab, or no answer in time. |

`describe(code)` gives a short sentence for the user.

### What PenLab draws, and when

- **The page, fitted, never cropped.** The user's view of the page (between the toolbars) is widened or heightened to your `width` / `height` shape, as on a projector, so the picture shows a little more page at the sides rather than cut anything off. Pass your encoder's real buffer size.
- **Frames only when something changes.** While the user writes, pans or the laser fades, PenLab draws at the display's rate (up to 120 a second); on a still page it draws nothing. Repeat the last frame yourself if your encoder needs a steady rate (the Screen recorder's GL relay does).
- **A first frame at once.** Right after `start`, PenLab draws the open page, or an empty desk when the library is open, so you can tell "PenLab draws" from "nothing arrives".
- **No notebook.** When the notebook is closed (the library, or a locked folder's notebook closing as PenLab is left), PenLab draws an empty desk. When PenLab is left with the notebook still open (home, another app), the last frame stays. A notebook opened later, or PenLab's screen recreated (rotation), is followed from its first frame.
- **How it looks.** Committed ink is drawn as round lines of the brush's base width, as on the projector: pressure-varying width, tilt and brush textures are not reproduced. The lasso and its handles, rulers and protractors, the eraser circle, menus, panels and chips are not drawn. A selection being dragged or resized shows at its new place when it is dropped (selected pictures are hidden during the drag); lines drawn along the ruler and straight lines show once finished; a text box shows its text once it is committed.

### What PenLab guarantees

- **Checked at every start, strictly.** PenLab's exported service `dev.penlab.app/.plugins.host.PageCaptureService` (`PenLabBridge.HOST_PAGE_CAPTURE_SERVICE`, AIDL `IPenLabPageCapture`) reads the calling app's own packages at `check` and `start`: one must be an installed plugin app whose manifest `id` is the one you send, that declares `pageCapture` and is switched on, and PenLab's screen must be open. One capture at a time; a second `start` from the same app replaces its capture.
- **Switching off ends it.** If the user switches your plugin off while it captures, or PenLab switches it off after a crash, or an update drops `pageCapture`, PenLab stops drawing and lets go of the Surface and calls `onLost` with `PAGE_CAPTURE_SWITCHED_OFF`: end your recording then, or it goes on with the last picture. (Without the SDK's client, send an `IPenLabCaptureOwner` as the owner to be told.) A plugin switched off after a crash is refused with `PAGE_CAPTURE_SWITCHED_OFF` until PenLab restarts or the user taps **Try again**. Leaving PenLab does not end a capture (the last frame stays).
- **The Surface is held only while capturing.** PenLab lets go of it on `stop` (which returns once PenLab no longer draws into it), on a replacing `start`, and when your process dies (every call carries a binder object of your process that PenLab watches; it must be your own, such as a new `Binder()`: a binder object that lives in PenLab's process is refused with `PAGE_CAPTURE_BAD_REQUEST`, and a status with one is ignored, because PenLab could not notice your process dying).
- **PenLab restarting.** If PenLab's process dies while you capture, the client stays bound; when Android brings PenLab back, it starts the capture again on the same Surface, and calls `onLost` if PenLab refuses (its screen is not open then, for example), if PenLab is not back within about 5 seconds, or if it was updated. Until then your encoder gets no new frames.
- **The pen comes first.** The page is drawn on its own thread from snapshots the note screen publishes at most once per frame; the pen's own path is unchanged. Drawing a second picture still costs the tablet some GPU time while you record.

## Media

The `media` capability uses the same service-call channel (calls PenLab to the plugin, 10 s timeout) plus a second, reverse channel: PenLab offers an exported service, `dev.penlab.app/.plugins.host.MediaHostService`, which a media plugin binds through `PenLabHostClient`. See [media](media.md).

## Compatibility with older PenLab versions

The bridge version stays 2 while changes are additive, so a plugin built with a newer SDK can run on an older PenLab. The request tells you what the PenLab in front of you can do:

| Check | Where | Means |
|---|---|---|
| `PluginRequest.strokesFormat >= 1` | Service calls | PenLab reads a returned strokes file. 0: it ignores one and would place no ink; answer with `Error("Update PenLab ...")` or use pictures. |
| `PluginRequest.itemsFormat >= 1` (`canReplaceItems`) | Service calls | PenLab sends `selection.items` and honours `replaces`. |
| `"screen-inputs" in ScreenRequest.hostFeatures` | Screens | PenLab honours `inputs`. |
| `"rename" in ScreenRequest.hostFeatures` | Screens | PenLab understands a `Rename` result (an older one treats it as malformed and switches your plugin off). |
| `"open-target" in ScreenRequest.hostFeatures` | Screens | PenLab understands an `OpenNotebook` (`"type": "open"`) result. |
| `"folder-menu" in ScreenRequest.hostFeatures` | Screens | PenLab supports `folderMenu` screen placement and `folderNotebooks` input. |
| `"background-work" in ScreenRequest.hostFeatures` | Screens | PenLab takes over a screen's long work: a `"working"` result, then `penlab:work-result` (see [Handing long work to PenLab](#handing-long-work-to-penlab)). |
| `"page-capture" in ScreenRequest.hostFeatures` | Screens | PenLab can draw the page into your Surface. A service, tile or activity of your own asks `PenLabPageCaptureClient.probe` instead: it answers `PAGE_CAPTURE_UNAVAILABLE` on an older PenLab (see [Recording the page](#recording-the-page)). |
| `"plugin-status" in ScreenRequest.hostFeatures` | Screens | PenLab shows status chips and reads the manifest's `settings`. A service or tile cannot see host features and does not need to: `PenLabStatusClient` does nothing on an older PenLab (see [Showing an ongoing state](#showing-an-ongoing-state)). |

See [versioning](index.md#versioning) for how these relate to `API_VERSION`.
