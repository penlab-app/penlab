# FAQ

## Getting started

**Do I need to fork PenLab to write a plugin?**
No. A plugin is a separate app. You need the `plugin-sdk` module, though, and there is no published Maven artifact: see [get the SDK](quickstart.md#get-the-sdk). Adding a module to a checkout of the repository is the simplest route.

**Which language and UI toolkit?**
The sample and the SDK are Kotlin, and the sample screen uses plain Android views. A screen is your own activity, so you can use any toolkit you can use in an Android app. The SDK is an ordinary Android library, but the repository only builds and tests Kotlin plugins.

**Which Android versions?**
PenLab, the SDK and the sample use `minSdk = 30` (Android 11). A plugin must be installed on the same device as PenLab.

**Why are there two things called `API_VERSION`?**
`dev.penlab.plugin.API_VERSION` (1) is the in-process API of PenLab's built-in plugins. `PenLabBridge.API_VERSION` (2) is the bridge version, the one that goes in your manifest. See [versioning](index.md#versioning).

**The sample says "Word count" but counts strokes.**
Yes. It counts selected strokes and points. Real word counting would need handwriting recognition, which a plugin can do itself on the selection picture.

## What a plugin can and cannot do

**Can a plugin add a pen, a tool or a button to the toolbar?**
No. Plugins add menu entries (see [where entries appear](capabilities.md#where-entries-appear)), a top-bar button for a screen, and importers.

**Can a plugin draw on the page while the user writes, or listen to strokes?**
No. Nothing of a plugin runs on the ink path. Plugins act after the user taps an entry. The in-app `StrokeListener` exists but is not available to plugin apps.

**Can a plugin export a notebook to a new format?**
Not as an exporter capability: there is no manifest kind for one. A plugin can, however, offer a page action or screen, receive a selection or (with the `notebook` input) pictures of the written pages, and write a file wherever it is allowed to. It cannot read the notebook's strokes beyond the selection.

**Can a plugin draw its own kind of page object?**
No. Items with your own `typeId` are stored but drawn as a grey box. Use text boxes, pictures, ink pictures, or real strokes.

**Can a plugin read the whole page or notebook?**
Only as pictures, and only from a screen that declared `page` or `notebook` as `inputs`. A page action gets the current selection only.

**Can a plugin change existing content?**
It can replace selected items (`replaces`) and rename the open notebook. It cannot delete or edit other content.

**Can a plugin have a settings page?**
Not one drawn by PenLab (`SettingsEntry` is not wired). Put settings in your own app: a screen capability, or an activity the user opens from the launcher.

**Can I show progress for a long job?**
A page action has a "Running…" message with a Cancel action, but no progress API and a 60 s limit. For anything longer or interactive, use a [screen](capabilities.md#screens) and show your own progress.

**Can my plugin keep running in the background?**
PenLab binds your service for one call at a time and unbinds it. Android may stop your process between calls, so keep no state in memory. Do not rely on a background process.

## Manifest and menus

**Why does my entry not show up?**
Check, in order: the plugin is switched on in Settings; the manifest has no "Cannot be used" reason; the capability has a valid `id`, `label` and (for page actions) `selection` or (for screens) `placement` and `activity`; you are looking in the right menu (see [where entries appear](capabilities.md#where-entries-appear)); no other plugin uses the same manifest `id`.

**Why is my plugin "Not verified"?**
Only plugins signed with PenLab's own certificate are Trusted. See [security](security.md#trusted-and-not-verified).

**Where does a `pageAction` with `selection: "any"` appear?**
In both the lasso More menu and the file menu.

**Can a page action go in the toolbar More panel or the top bar?**
No. Those are for screens (and media). Make a screen if you want one of those places.

**Why does my relative activity name not resolve?**
`".PanelActivity"` is joined to the app's `applicationId`, not to the Kotlin `namespace`. Use a full class name if they differ.

**How do I give my entry an icon?**
Add a single-colour vector drawable and set `"icon": "@drawable/ic_name"` on the capability. PenLab tints it with its accent colour. See [icons](manifest.md#icons).

**Can two capabilities share an id?**
Do not. `run` receives only the id, so they would be indistinguishable.

## Data

**What unit are positions in?**
Millimetres of paper, in notebook space: x from the left, y from the top of the first page, with a 12 mm gap between pages. See the [data model](data-model.md#coordinates-and-units).

**What colour should my ink be?**
A paper colour, the colour it has on white paper (black is `0xFF000000`). PenLab inverts lightness on a dark page.

**Why is my picture stretched?**
PenLab stretches a picture to the box you give. Compute the box from the picture's aspect ratio, or give an empty box to let PenLab use 60 mm width at the picture's aspect ratio.

**Why did my result come out smaller than I asked?**
PenLab scales large results: to at most 65 % of the visible screen when nothing was selected, and to about 1.15 times the selection's size when something was. See [where the result lands](bridge.md#where-the-result-lands).

**Can I style a text box?**
No. Text is black paper ink at a fixed size; you set the text and the box.

**What are the size limits?**
See the [limits table](data-model.md#limits-at-a-glance).

**Why do I not get the pen type or layer of selected strokes?**
In the current PenLab, `family` is always `pressure` or `highlighter` and `layer` is `-1` in what you receive. Strokes you return can use all four families and any layer.

## Running and failing

**What does PenLab do when my plugin crashes or hangs?**
It switches the plugin off until PenLab restarts, shows one message, and keeps running. The user can tap **Try again** in Settings. See [bridge](bridge.md#what-happens-when-something-goes-wrong).

**What happens if my `onRun` throws?**
The SDK turns the exception into `PluginResult.Error(message)`, which the user sees as "“Name”: message". The plugin stays on. Nothing is logged for you: log it yourself.

**How long do I have?**
60 seconds for page actions, 180 for importers, 10 for media calls, binding included.

**Are calls made one at a time?**
PenLab runs one page action or screen at a time, but your service's binder threads can in principle be called concurrently (for example a cancel while a call is running), so keep shared state thread-safe.

**How do I know the PenLab is new enough?**
Check `PluginRequest.strokesFormat`, `itemsFormat` and `ScreenRequest.hostFeatures` for the feature you need.

## Security and privacy

**What can my plugin see?**
Only what PenLab sends for the call: the selection, page facts, and the pictures or file you asked for. See [security](security.md#what-a-plugin-can-and-cannot-reach).

**Do the manifest's `permissions` give my app permissions?**
No. They are labels PenLab shows to the user. Android permissions come from your own `AndroidManifest.xml`.

**Can I use the network?**
Yes, if your app declares the Android permission. Say so in the JSON `permissions` and do not send the user's notes anywhere without telling them. See the [guidance](security.md#guidance-for-plugin-authors).

## Publishing and licence

**How do users get my plugin?**
They install your APK: from a file in **Settings › Plugins**, like any APK, or through Obtainium. See [publishing](publishing.md).

**Will my plugin keep working when PenLab updates?**
As long as the bridge version stays 2. There is no written promise beyond that; see [compatibility](publishing.md#compatibility).

**What licence must my plugin have?**
See [licence](publishing.md#licence): the SDK is part of a GPL-3.0 repository and ends up in your APK, so assume GPL-3.0 applies, and ask the maintainers if you want something else.

**Can I add a plugin to PenLab's own repository?**
Contributions are decided by the maintainers; the sample shows how a plugin is built next to the app. Ask before you invest the time.
