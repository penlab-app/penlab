# Plugin developer guide

PenLab is a small handwriting notebook. Everything beyond its core (pen, pages, PDF, search, export) can be added by **plugins**. This guide teaches you to write one, and documents exactly how PenLab and a plugin work together.

## What a plugin is

A PenLab plugin is **a separate Android app**. It is not code loaded into PenLab, and PenLab is never rebuilt for it. You build an ordinary APK that contains:

- a **service** that PenLab can find (it declares the action `dev.penlab.PLUGIN`),
- a small **JSON manifest** that lists what the plugin offers, and
- optionally, **activities** of your own that PenLab opens for a result.

When the plugin is installed, PenLab finds it by itself and lists it in **Settings › Plugins**. The user switches it on, and its entries appear in PenLab's menus. If a plugin crashes, hangs or answers nonsense, PenLab switches that plugin off for the session and carries on. No plugin code ever runs while the pen is down.

!!! note "Users, not developers?"
    The user-facing description (installing, switching on and off, trust) is in the [user guide](../guide/plugins.md).

## What plugins can do

Each thing a plugin adds is a **capability**, declared in the manifest.

| Kind | In one line |
|---|---|
| [`pageAction`](capabilities.md#page-actions) | A menu button that receives the selected ink and items and returns items, ink, text or a message. |
| [`screen`](capabilities.md#screens) | Your own activity, opened from a menu or a top-bar button, that hands a result back. Use it for anything with an interface. |
| [`importer`](capabilities.md#importers) | Reads a file type into a new notebook (pages, text, pictures, ink, a background PDF). |
| [`media`](media.md) | Records or plays media in step with the user's writing. Advanced. |
| [`recogniser`](capabilities.md#recognisers) | Reserved. Read from the manifest but not used yet. |

A plugin app **cannot** add exporters, new pens, drawing code for new object types, panels, or settings pages, and cannot run while the user writes. See [what plugin apps cannot do](capabilities.md#what-plugin-apps-cannot-do).

## How it works at a glance

```text
 1. Discovery     PenLab finds exported services with action dev.penlab.PLUGIN
 2. Manifest      PenLab reads res/raw/penlab_plugin.json (id, name, apiVersion, capabilities)
 3. Consent       The user switches the plugin on in Settings > Plugins
                  (a plugin signed with PenLab's own certificate starts on)
 4. Menus         Each capability's entry appears in the place the manifest asks for
 5. Host call     The user taps an entry:
                    service call -> PenLab binds your service, calls run(), unbinds
                    screen       -> PenLab starts your activity for a result
 6. Result        You answer with items, strokes, text, a message or a notebook
 7. Placement     PenLab checks the answer, places it as one undo step, or shows the message
```

Data goes in as a JSON request plus files (a picture of the selection, the strokes, the original photos), and comes back as a JSON result plus files. Positions are millimetres of paper. See the [data model](data-model.md) and the [bridge](bridge.md).

## What you need

- JDK 17 or newer and the Android SDK with platform 36 (the same as building PenLab).
- A tablet or emulator running Android 11 (API 30) or newer, with PenLab installed. PenLab, the SDK and the sample all use `minSdk = 30`.
- The **plugin SDK** (the `plugin-sdk` module of the PenLab repository). There is no published Maven artifact yet; the [quickstart](quickstart.md#get-the-sdk) shows the ways to get it.

## Versioning

Several numbers are called a version, and they mean different things. Only the first one goes in your manifest.

| Number | Where | Value | Meaning |
|---|---|---|---|
| **Bridge version** | `PenLabBridge.API_VERSION`; `"apiVersion"` in your manifest; `IPenLabPlugin.apiVersion()` | `2` | The contract between PenLab and a plugin app. PenLab loads a plugin only if this equals what PenLab speaks. There is no range: it must match exactly. |
| In-process API version | `dev.penlab.plugin.API_VERSION` (module `plugin-api`) | `1` | Version of the in-app plugin API that PenLab's own built-in plugins use. Plugin apps do not use it, although PenLab's adapters report it for them. Do not confuse it with the bridge version. |
| Strokes format | `PluginRequest.strokesFormat`, `StrokesBinary.VERSION` | `1` | Version of the binary strokes file. `0` from a PenLab too old to read one. |
| Items format | `PluginRequest.itemsFormat`, `PenLabBridge.ITEMS_FORMAT` | `1` | Whether PenLab sends selected items and honours `replaces`. `0` from an older PenLab. |
| Host features | `ScreenRequest.hostFeatures` | strings | What PenLab does for screens: `screen-inputs`, `rename`. |
| Host interface version | `PenLabBridge.HOST_API_VERSION` | `1` | Version of the interface a media plugin calls back into. |

New abilities are added **without** changing the bridge version when they are additive. Instead they are advertised in the request (`strokesFormat`, `itemsFormat`) or in `hostFeatures`, so a plugin built against a newer SDK can still load on an older PenLab and check for what it needs. A change that is not additive would raise the bridge version, and every plugin written for the old one would then show "Cannot be used: needs bridge API 2, this PenLab speaks 3". The repository has no written compatibility policy beyond this behaviour; see [publishing](publishing.md#compatibility) for what is and is not promised.

## Where to start

1. **[Quickstart](quickstart.md):** build and install a working plugin from `sample-plugin` in about half an hour.
2. **[Manifest reference](manifest.md):** every field of `penlab_plugin.json`, with the rules and the error messages.
3. **[Capabilities](capabilities.md):** what each kind does, where it appears, what it receives and returns, with examples.
4. **[Data model](data-model.md):** strokes, items, pictures, coordinates, colours, limits.
5. **[Bridge](bridge.md):** the IPC contract, timeouts, crashes, screens in detail.
6. **[Security](security.md):** the trust model, and guidance for plugin authors.
7. **[Testing and debugging](testing.md):** unit tests, device testing, log tags, common failures.
8. **[Publishing](publishing.md):** signing, GitHub Releases, updates, compatibility.
9. **[FAQ](faq.md):** short answers.
10. **[Media capability](media.md):** only if you record or play media.

## Where the code lives

All of this is in the PenLab repository:

| Module or folder | What it is |
|---|---|
| `plugin-sdk/` | What a plugin app uses: `PenLabPluginService`, `PenLabBridge`, `PenLabScreenContract`, the wire types and codecs, `PenLabHostClient`, the AIDL interfaces. |
| `sample-plugin/` | A complete, tiny plugin app: a page action and a screen. Copy it to start. |
| `plugin-api/` | The in-process API (`dev.penlab.plugin`), used by PenLab's built-in plugins. Mirrors the data a plugin app sees. |
| `app/src/main/kotlin/dev/penlab/app/plugins/` | PenLab's side: discovery, consent, transport, result mapping, the registry. |

The code is the final authority. When this guide and the source disagree, the source is right: please report the difference.
