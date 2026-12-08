# Security and trust

A plugin is a full Android app that the user installs and chooses to switch on. PenLab limits what it hands over and who may talk to whom, but it does **not** sandbox your app. This page explains the trust model, exactly which checks exist, and what that means for you as an author.

## Trusted and Not verified

When PenLab discovers a plugin it compares the plugin's signing certificate with its own (`PackageManager.checkSignatures`).

| Label in Settings | Meaning | Initial state |
|---|---|---|
| **Trusted** ("Signed with PenLab's own certificate") | Same certificate as PenLab, so it comes from whoever holds PenLab's signing key. | On |
| **Not verified: from another developer** | Any other certificate. PenLab cannot vouch for it. | Off until the user switches it on |

Consequences for you:

- You cannot sign with the project's release key, so **a plugin you publish is always "Not verified"** on a user's device. That is the normal case, not a problem with your plugin.
- If you build PenLab yourself with your own key and sign your plugin with the same key, your own PenLab labels it Trusted. That is useful for development (see [testing](testing.md#trusted-during-development)) and for a fork, but it says nothing to other users.
- "Trusted" only changes the starting state and skips the consent dialog. A Trusted plugin goes through the same bridge checks, timeouts and crash isolation as any other.

## The consent dialog

The first time the user switches on a plugin that is not trusted, PenLab shows a dialog titled **Switch on “Name”?** with the button **Switch on**. The text is:

> This plugin comes from another developer (*package name*); PenLab cannot vouch for it.
>
> When you use it, it receives what you give it: the ink and items you select, or the file you import with it. It can add things to your pages. It declares no extra permissions. *(or: It declares these permissions: network.)*
>
> You can switch it off here at any time.

The user's consent is remembered per **package name**, together with what it covered: the plugin's sensitive reach (a [`pageCapture`](manifest.md#pagecapture) capability, a screen that reads `folderNotebooks`, and each declared permission) and the SHA-256 of its signing certificate. Switching off never asks. An update that keeps the same signing key and gains nothing sensitive stays on without a new question; dropping something never asks either. An update that **adds** something sensitive, or an APK signed with **another certificate**, is switched off until the user agrees again, and the dialog then starts with "It changed since you switched it on". A key change you prove with Android's [key rotation](https://source.android.com/docs/security/features/apksigning/v3) (the new APK carries a lineage from the old key) counts as the same developer. Consents given in PenLab 0.1.4 and older are taken to cover the plugin as it is when the new PenLab first sees it. If you change your package name, you are a new plugin and users are asked again.

## Permissions

There are two different things called permissions:

1. **`permissions` in `penlab_plugin.json`:** free-form strings that **you declare** and PenLab only *displays* (in Details and in the consent dialog). PenLab does not check them against your Android manifest and they grant or restrict nothing. Their value is honesty: list everything the user should know, for example `network`.
2. **`<uses-permission>` in your `AndroidManifest.xml`:** what Android actually grants your app. Android's own rules apply (runtime prompts, "special access" such as unknown-app installs).

Keep them consistent. PenLab will not stop your app from using a permission you did not list, but a plugin whose Details say "Declares no permissions" and which uses the network is misleading its user.

## What a plugin can and cannot reach

**Through the bridge,** a plugin receives only:

| Data | When |
|---|---|
| The selected strokes, a picture of the selection, the selected items (with original pictures, up to 8) | A page action or screen run with a selection |
| The notebook id, page number, page size, whether the page is dark | Any page action or screen |
| The notebook title and folder, the selection bounds, PenLab's theme | Screens |
| A picture of the current page | A screen that declared `page` |
| Pictures of up to 60 written pages of the notebook | A screen that declared `notebook` |
| Read-only notebook metadata (`id`, `title`, `folder`, `pageCount`, `modified`) under the current folder or locked root | A screen that declared `folderNotebooks` (only after the user unlocks the folder, if locked; never ink, text, or images) |
| The file the user chose | An importer |
| Recording commands | A media plugin |

It receives nothing when the user is not using it: PenLab does not push data, and a plugin that is off is never called. A plugin cannot ask PenLab for other notebooks, the library, PenLab's settings, or other plugins.

**Through the bridge, a plugin can only add** things to the page, show text or a message, or rename the open notebook (the title is cleaned first). It cannot delete or alter existing content, with one controlled exception: `replaces` can swap an item **that was in this call's request**, once per id, in one undo step. Everything a plugin places is a single undo step, and the user can undo it.

**Beyond the bridge, PenLab does not protect the user's data.** Your plugin is an ordinary Android app. PenLab keeps notebooks in a shared storage folder (`Documents/PenLab`) with the "All files access" permission, so any app that the user has granted similar storage access can read them; PenLab cannot prevent that and does not try. "A plugin cannot reach X" holds for the bridge only. Users should install plugins only from people they trust, and this is why the consent dialog says so.

## Who may call whom

There are four directions of calls. Each has its own check.

### PenLab calls your service: `CallerPolicy`

Your exported service accepts calls from anyone, so `PenLabPluginService` checks every `run` and `cancel`:

```kotlin
CallerPolicy.isAllowed(
  callerPackages,                       // packages of the calling UID
  requireSameSignature,                 // your override, default false
  { packageManager.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH },
  hostPackage = "dev.penlab.app",
)
```

- The caller's UID must include the package `dev.penlab.app`. Anything else gets a `SecurityException`.
- A call from your own UID is allowed (this is what makes in-app tests possible).
- `requireSameSignature` (default **false**) additionally demands that the caller is signed with your own certificate. Leave it off for a normal plugin: PenLab's "Trusted" label and the user's consent already decide which plugins it talks to. Turn it on (`override val requireSameSignature = true`) only for a plugin that must work with a PenLab you built, for example in a fork.

!!! note "What the package check does and does not prove"
    Android guarantees that an installed app can only be updated by an APK signed with the same key, so nobody can replace a real PenLab with an impostor. It does not stop someone installing an app named `dev.penlab.app` on a device where PenLab is not installed. If your plugin does something sensitive, set `requireSameSignature` or ask the user for their own confirmation inside your app.

### PenLab starts your activity: `isCalledByPenLab`

An exported activity can be started by any app. Start every screen with `PenLabScreenContract.isCalledByPenLab(this)` and `finish()` when it is false. It checks that the calling activity's package is `dev.penlab.app`, which needs the activity to have been started for a result (PenLab does that).

### Your plugin calls PenLab: `MediaHostService`

Only media plugins call PenLab, through the exported `MediaHostService`. `MediaCallerPolicy` allows a call only when the calling UID owns the `pluginId` it names, and that plugin is one PenLab hosts right now (on, not crashed, declaring `media`). Everyone else gets a `SecurityException`. See [media](media.md).

### PenLab reads your files

Result files of a screen come back as content URIs. PenLab follows only URIs of a content provider **owned by your own package** (`ScreenLaunch.read` resolves the authority and compares the package), so it cannot be made to read another app's data through your answer. `PenLabResultProvider` is read-only, not exported, serves only files directly inside your `cache/penlab-results` and refuses any name that would leave that folder.

Request files for service calls are `ParcelFileDescriptor`s opened read-only. For screens, PenLab shares content URIs of its own FileProvider with a one-time read grant; they are valid for the time the screen runs and the scratch files are deleted afterwards.

## Limits that protect PenLab from a misbehaving plugin

| Limit | Value |
|---|---|
| Time for a page action | 60 s (importer 180 s, media calls 10 s) |
| Result picture | 8 MB |
| Result custom payload | 1 MB |
| Result strokes file | 64 MB; 2,000,000 strokes; 2,000,000 points per stroke |
| Notebook title (rename) | 80 characters, controls removed |
| Pen width | clamped to 0.05 to 50 mm |
| Layers created by an import | at most 16 |
| Manifest | 256 KB |

A result that breaks them (or the format) is a malformed answer and switches the plugin off for the session; see [bridge](bridge.md#what-happens-when-something-goes-wrong).

## Guidance for plugin authors

- **Ask for as little as you can.** Declare in `AndroidManifest.xml` only the permissions you need and list them in the JSON `permissions`. Do not request storage, location, contacts or the like unless the feature is that.
- **No network unless the feature needs it,** and say so (`"permissions": ["network"]`). Never send the user's ink, pictures or notebook ids anywhere without telling the user what is sent and where, before it is sent. If you use a web service, say which one in your description.
- **Do not keep the user's ink.** Work on what you receive during the call. Do not write strokes or pictures to places that outlive the call (logs, shared storage, analytics) unless the user asked you to. Delete temporary files; PenLab deletes only its own scratch files.
- **Do not log content.** Stack traces and counts are fine; text, coordinates and file names of the user's notes are not. Remember that `PenLabPluginService` turns an exception into an error message shown to the user, so do not put private data in exception messages.
- **Keep secrets out of the APK.** Anything in your APK can be read. Store a user's API key in your own app's private storage and let them enter it in a screen of yours.
- **Check the caller.** Always call `isCalledByPenLab` in screens. Consider `requireSameSignature` if your service does something sensitive.
- **Fail with `PluginResult.Error`,** not with a crash: a crash switches you off.
- **Do not trust your inputs.** Item text, titles and file names come from the user's notebook. A malformed `strokes.json` or picture should return an `Error`, not take your process down.
- **Be honest in your name and label.** Users see the name and the plugin's package name in the dialog. Do not imitate PenLab or another developer.
- **Respect the licence.** See [publishing](publishing.md#licence).
