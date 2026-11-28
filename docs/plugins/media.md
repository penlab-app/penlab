# Media capability

!!! note "Advanced, and optional"
    Most plugins never need this page. The `media` capability is for plugins that record or play time-based media (audio, for example) while the user writes. It is the only capability with a connection from the plugin back to PenLab.

This page documents the public contract: the manifest entry, the calls PenLab makes to your plugin, and the calls your plugin makes to PenLab. Only the SDK types and the host's observable behaviour are described.

## What it does

PenLab does the bookkeeping, and your plugin does the media:

- While a recording of the open notebook is live, every stroke the user finishes is stamped with a **mark**: which recording it belongs to and how far into it the stroke began.
- A finger tap on marked ink asks your plugin to play that recording from just before that moment, and PenLab highlights the ink being played.
- PenLab shows a recording pill in the top bar with the elapsed time, a level meter, pause/resume and stop.

Your plugin owns the recorder or player, the media file, and the notification and permission handling. PenLab never touches the media. Without a media plugin switched on, marked ink is just ink.

## Manifest

```json
{ "kind": "media", "id": "record", "label": "Record", "icon": "@drawable/ic_record",
  "placement": "topBar", "screen": "recordings", "startActivity": ".StartActivity" }
```

| Field | Type | Default | Rules |
|---|---|---|---|
| `placement` | string | `"moreMenu"` | `"topBar"` (a button in the top bar, which is also where the pill appears), `"moreMenu"` (the toolbar's More panel) or `"fileMenu"` (the file menu). An unknown value is treated as `"moreMenu"`. |
| `screen` | string | none | The `id` of a `screen` capability of the same plugin, for example a list of recordings. It appears under its own `placement`. Dropped if it is not a plain id. |
| `startActivity` | string | none | An activity (class name, or relative to the package like a screen's `activity`) that PenLab opens to start recording instead of sending a start command. See [starting from the foreground](#starting-from-the-foreground). Dropped if it contains characters other than letters, digits, `_`, `.` and `$` or is longer than 256 characters. |

While a recording is live PenLab shows no start entry; the pill has the controls. Only one recording can be live at a time.

## Calls from PenLab to your plugin

These are ordinary bound service calls (see the [bridge](bridge.md#service-calls)) with a **10 second** timeout, made to your `PenLabPluginService.onRun`. They are bound with `BIND_INCLUDE_CAPABILITIES` so your process stays visible to PenLab; that flag does not by itself let a bound service start a foreground service (see below).

| `call.capabilityId` | Helper on `PluginCall` | Meaning |
|---|---|---|
| `media:command` (`PenLabBridge.CAP_MEDIA_COMMAND`) | `mediaCommand`, `mediaNotebookId` | `start`, `pause`, `resume` or `stop` (`PenLabBridge.MEDIA_*`). |
| `media:seek` (`CAP_MEDIA_SEEK`) | `mediaSeekRef`, `mediaSeekPositionMs`, `mediaSeekRecordingIndex` | The user tapped marked ink: play recording `ref` from `positionMs`. |

**`media:command`.** The request carries the open notebook in `page` (its `notebookId`, so you can file a recording under it). `start` always names the notebook open now. The other commands act on the live recording, so they name its notebook, and carry no `page` if a different notebook is open. Answer with `PluginResult.None`, or with `Error` or `Message` text for PenLab to show. A failed `stop` ends the pill anyway.

**`media:seek`.** `ref` is the reference you gave PenLab in `mediaStarted`. `positionMs` already includes a 2 second lead, so a sentence is heard from its beginning. `recordingIndex` is the recording's index in the notebook's list; report it back in `playbackPosition` so the highlight follows even if you do not recognise `ref`.

### Starting from the foreground

Android refuses to start some kinds of foreground service (those using sensors such as the camera or location) from the background, and a plugin's bound service counts as background even while PenLab is in front. If your plugin needs this, declare `startActivity`. PenLab then opens that activity instead of sending `media:command start`:

- It is started with `startActivityForResult` and no animation, with the same extras a screen gets (capability id, notebook id, page index and size, dark page, theme; no selection). Check `PenLabScreenContract.isCalledByPenLab(this)`.
- The activity should be transparent. It asks for any missing permission, starts your foreground service and finishes at once. The result it sets is ignored.
- If PenLab cannot launch the activity, it falls back to sending `media:command start` over the binder.
- With no notebook open and a `startActivity` declared, PenLab shows "Open a notebook first, then record." and starts nothing.

Pause, resume and stop always go over the binder. Call `mediaStarted` only after your recorder is really running.

## Calls from your plugin to PenLab

PenLab exports a service, `dev.penlab.app/.plugins.host.MediaHostService` (`PenLabBridge.HOST_MEDIA_SERVICE`), implementing the AIDL interface `IPenLabHost`. Use `PenLabHostClient` rather than binding it yourself:

```kotlin
val host = PenLabHostClient(applicationContext, "dev.example.penlab.media")   // your manifest "id"
Thread {
  host.connectBlocking()                                // never on the main thread
  val index = host.mediaStarted("content://...")        // your opaque reference; -1 means "not marked"
  // ...
}.start()
```

Every method of `PenLabHostClient` is safe to call when PenLab is not installed or not running: it does nothing and returns the "no" value (`-1`, `false`, `0`), and never throws.

| `PenLabHostClient` | `IPenLabHost` call | Meaning |
|---|---|---|
| `connect(whenConnected)` / `connectBlocking(timeoutMs = 5000)` / `disconnect()` | | Bind, wait for the connection, unbind. `connect` returns false if PenLab is absent or refuses; `whenConnected` runs on the main thread and again after PenLab restarts. |
| `isConnected` | | True while bound and PenLab's process is alive. |
| `apiVersion()` | `apiVersion()` | The host interface version (`PenLabBridge.HOST_API_VERSION`, 1); 0 when not connected. |
| `mediaStarted(ref, startElapsedRealtimeMs)` | `mediaStarted(pluginId, ref, startElapsedRealtimeMs)` | A recording of the open notebook started. Returns its index, or -1. |
| `mediaPaused(at)` / `mediaResumed(at)` | `mediaPaused`, `mediaResumed` | Pause and resume. Ink written during a pause gets no mark. |
| `mediaStopped()` | `mediaStopped(pluginId)` | The recording ended; the pill goes away. |
| `playbackPosition(recordingIndex, positionMs, playing)` | `playbackPosition(...)` | Player progress, a few times a second while playing and once on pause or stop. |
| `level(level)` | `level(pluginId, level)` | A level from 0 to 1 for the pill's meter. At most about ten a second; faster calls are dropped. |

All times are on `SystemClock.elapsedRealtime()`. The `pluginId` is the `id` of your manifest.

### Rules PenLab applies

- **`ref`:** your opaque reference to the recording (a content URI, a path). It must not be blank, must be at most 1024 characters (`MAX_MEDIA_REF_LENGTH`) and must contain no control characters (U+001F included). Otherwise `mediaStarted` returns -1. PenLab stores it in the notebook and hands it back in `media:seek`. If an identical reference is already stored, its index is reused.
- **Index returned:** -1 also means no notebook is open, or another plugin is already recording. The same plugin starting again replaces its own live recording. With -1 your recording still works; its ink just carries no marks.
- **Clocks:** a start in the future, or more than a minute in the past, is treated as "now".
- **Pauses:** pause and resume times are clamped to the present, and never before the recording or the pause began.
- **Stamping:** the mark records where the stroke *began* on the recording's own clock with pauses left out. A stroke that began during a pause, or in another notebook, gets no mark. Nothing runs on the pen's path: the stamp is a cached snapshot read and a little arithmetic at pen-up.
- **Failed starts:** if you say "started" and then stop within 10 seconds having sent no `level` or `playbackPosition` and with no stroke marked, PenLab removes the reference it just appended (and only if it is still the last entry), so a recording that never started leaves nothing behind.
- **Playback reports** are accepted for the live recording, for the index of the last seek, and for any index in the open notebook's list; others are dropped. A report older than 15 seconds is considered stale and the highlight goes.
- **Closing PenLab** ends PenLab's side of a recording. Your recorder goes on, unmarked. A plugin that is switched off or crashes loses its live recording in PenLab the same way.
- **Several media plugins:** a seek goes to the plugin that is recording, otherwise to the first one that is on.

### Who may call `MediaHostService`

The service is exported, so every call is checked: the calling UID must own the `pluginId` you pass, and that plugin must be one PenLab is hosting right now (switched on, not crashed, declaring `media`). An app that is not a plugin, a plugin that is off, and a plugin that speaks as another plugin all get a `SecurityException`. If no PenLab screen is alive, every call quietly does nothing. See [security](security.md#who-may-call-whom).

## Notebook bookkeeping

The notebook keeps its list of recording references in `notebook.properties` (key `recordings`). PenLab owns it. Entries are only ever appended, never removed from the middle or reordered, because a stroke's mark holds an index into the list. Do not assume a reference is removed when the user deletes strokes.

## Testing

The pieces of this contract that can run on a JVM are tested in the repository (`MediaTimelineTest`, `MediaSessionsTest`, `MediaCallerPolicyTest`, `RecordingRefsTest`, `MediaPagesTest`, `MediaStartRouteTest`, `ExternalMediaTest`, and `WireTest` in the SDK). Read them for the exact edge cases.
