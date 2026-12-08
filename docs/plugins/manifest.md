# Manifest reference

Every plugin ships one JSON file, conventionally `res/raw/penlab_plugin.json`. It tells PenLab who the plugin is and which capabilities it offers. PenLab reads it without running any of your code, so a plugin that is not switched on costs nothing.

This page is the complete reference. For a worked example, see the [quickstart](quickstart.md).

## How PenLab finds the file

PenLab does not look for the JSON file by name. It looks for an exported service with the action `dev.penlab.PLUGIN`, and that service points to the file through a `<meta-data>` entry:

```xml
<service android:name=".MyService" android:exported="true">
    <intent-filter>
        <action android:name="dev.penlab.PLUGIN" />
    </intent-filter>
    <meta-data
        android:name="dev.penlab.plugin.manifest"
        android:resource="@raw/penlab_plugin" />
</service>
```

The constants are `PenLabBridge.ACTION` (`"dev.penlab.PLUGIN"`) and `PenLabBridge.META_MANIFEST` (`"dev.penlab.plugin.manifest"`). The resource can have any name, as long as it is a raw resource that holds JSON.

PenLab skips a service that is not `exported`, and it skips services of its own package. Declare one such service per app: the user's on/off choice and consent are stored per package name, so a second service in the same app would share them.

## Example

```json
{
  "id": "dev.example.penlab.demo",
  "name": "Demo plugin",
  "apiVersion": 2,
  "capabilities": [
    {
      "kind": "pageAction",
      "id": "count",
      "label": "Count strokes",
      "icon": "@drawable/ic_count",
      "selection": "required"
    },
    {
      "kind": "importer",
      "id": "csv",
      "label": "Spreadsheet (CSV)",
      "mimeTypes": ["text/csv"],
      "extensions": ["csv"]
    },
    {
      "kind": "screen",
      "id": "panel",
      "label": "Demo panel",
      "activity": ".PanelActivity",
      "placement": "moreMenu",
      "inputs": ["page"]
    }
  ],
  "permissions": ["network"]
}
```

!!! note "Examples on this page are made up"
    The ids, names and formats above are invented for illustration. Use your own reverse-domain id.

## Top-level fields

| Field | Type | Required | Rules |
|---|---|---|---|
| `id` | string | yes | 1 to 128 characters from `A-Z a-z 0-9 . _ -`. Used as the plugin's identity inside PenLab. |
| `name` | string | yes | Shown in Settings, in menu headings and in messages. Leading and trailing spaces are trimmed; it must not be empty. There is no length limit in the parser, so keep it short. |
| `apiVersion` | integer | yes | Must be exactly `2` (`PenLabBridge.API_VERSION`). |
| `capabilities` | array | no | Defaults to an empty array. A plugin with no capabilities is valid; it just adds nothing. |
| `permissions` | array of strings | no | Informational, see [below](#permissions). Blank entries are dropped. |
| `settings` | string | no | The `id` of one of your `screen` capabilities that holds your settings. See [below](#settings). |

Unknown top-level keys are ignored.

### `id`

Pick a reverse-domain style id that belongs to you, for example `dev.example.penlab.units`. Two rules matter in practice:

- It must be unique among the plugins PenLab is using. A plugin whose id is already taken (by a built-in plugin such as `dev.penlab.pdf`, or by another plugin app that is switched on) is skipped, and PenLab does not show that in Settings. The scan is sorted by package name, so the package that sorts first wins.
- **If you copy `sample-plugin`, change the id.** The sample uses `dev.penlab.sample`.

The id is not the Android package name. PenLab remembers the user's on/off choice and consent by package name, and uses the manifest `id` internally (crash isolation, media calls).

### `apiVersion`

PenLab loads a plugin only if `apiVersion` equals the bridge version it speaks. There is no range and no "at least". See [versioning](index.md#versioning) for what the number means and why there are two constants with similar names.

### `permissions`

An array of free-form strings such as `"network"` or `"camera"`. PenLab does **not** check them and they do **not** grant or restrict anything. They are what you tell the user: PenLab lists them under **Details** in Settings and repeats them in the consent dialog.

The permissions that Android actually enforces are the `<uses-permission>` entries in your own `AndroidManifest.xml`. Keep the two in step, and declare in the JSON everything the user should know about. See [security](security.md).

### `settings`

Names your settings screen, so people find it where they look for settings:

- **Settings › Plugins** shows a **Settings** button on your plugin's row (while the plugin is on);
- your [status chip](bridge.md#showing-an-ongoing-state), if you show one, gets a gear.

```json
"settings": "prefs",
"capabilities": [
  { "kind": "screen", "id": "prefs", "label": "Demo settings", "activity": ".SettingsActivity", "placement": "moreMenu" }
]
```

The screen keeps its own `placement` too (above, it also stays in the More panel). Opened from Settings or the gear, it is started like any screen (for a result, with the theme and `hostFeatures`), but **without a notebook**: `notebookId` is empty, `pageIndex` is -1, and none of its `inputs` are prepared, because Settings can be opened from the library. Its answer places nothing. A value that is not the `id` of one of your screens is ignored and the plugin still loads. An older PenLab ignores the key (check `"plugin-status"` in `hostFeatures` if a screen needs to know).

## Capability fields

Every capability is an object in the `capabilities` array. These fields are common to all kinds.

| Field | Type | Required | Rules |
|---|---|---|---|
| `kind` | string | yes | One of `pageAction`, `screen`, `importer`, `media`, `pageCapture`, `recogniser`. Any other value is ignored (see [leniency](#what-is-lenient-and-what-is-not)). |
| `id` | string | yes | Same character rules as the plugin `id`. Becomes the `capabilityId` your service receives. |
| `label` | string | yes | Button or menu text. Trimmed; must not be empty. |
| `icon` | string | no | `pageAction`, `screen` and `media` only. See [icons](#icons). |

If `id` or `label` is missing or invalid, that one capability is dropped and the rest of the manifest still loads.

**Duplicates.** Two capabilities with the same `kind` and the same `id` count as one: the first stays, the second is dropped. Capabilities of different kinds may share an `id`, but you should not do that: `run` is called with the `id` alone, so a `pageAction` and an `importer` with the same id would arrive at your `onRun` indistinguishable.

### `pageAction`

A button that sends your service the current selection and shows what you return. See [page actions](capabilities.md#page-actions).

| Field | Type | Default | Allowed values |
|---|---|---|---|
| `selection` | string | `"any"` | `"required"`: listed only in the lasso menu. `"none"`: listed only in the file menu. `"any"`: listed in both. |

Any other value for `selection` drops the capability.

### `screen`

An activity of yours that PenLab opens for a result. See [screens](capabilities.md#screens).

| Field | Type | Required | Default | Rules |
|---|---|---|---|---|
| `activity` | string | yes | | The activity class. `".PanelActivity"` and `"PanelActivity"` are relative to the plugin's **package name** (its `applicationId`), a name with a dot inside (`"com.example.PanelActivity"`) is used as given. Missing or blank drops the capability. |
| `placement` | string | no | `"moreMenu"` | `"selectionMenu"`, `"moreMenu"`, `"fileMenu"`, `"topBar"` or `"folderMenu"`. Any other value drops the capability. |
| `inputs` | array of strings | no | none | Extra data PenLab prepares: `"page"`, `"notebook"`, `"items"`, `"folderNotebooks"`. Unknown names are dropped, the screen stays. |

!!! warning "Relative activity names use the applicationId"
    A relative name is joined to the installed package name, not to the Kotlin `namespace`. If you set `applicationId` and `namespace` to different values, write the activity as a full class name.

The activity must be declared in your `AndroidManifest.xml` with `android:exported="true"`, otherwise PenLab cannot start it.

### `importer`

Reads a file type into a new notebook. See [importers](capabilities.md#importers).

| Field | Type | Default | Rules |
|---|---|---|---|
| `mimeTypes` | array of strings | empty | MIME types the importer claims. A subtype wildcard (`"image/*"`) and `"*/*"` match; matching is case-insensitive. Blank entries are dropped. |
| `extensions` | array of strings | empty | File name extensions. A leading dot is removed and the text is lower-cased (`".CSV"` becomes `csv`). Blank entries are dropped. |

PenLab does not require either list to be non-empty, but an importer with both empty is never chosen for any file. For a format that Android has no MIME type for, list `extensions` and leave `mimeTypes` empty. Do not claim `application/octet-stream` or `application/zip` to catch a custom format: that would send every unrelated binary file to your plugin.

### `pageCapture`

Asks for **page capture**: while the user records with your plugin, PenLab may draw the open page (and only the page) into a Surface of yours, such as your video encoder's input. See [Recording the page](bridge.md#recording-the-page).

```json
{ "kind": "pageCapture", "id": "page", "label": "Record only the page" }
```

Only `id` and `label` are read. It adds no button or menu entry. It is a permission the user is told about: the consent dialog says the plugin "receives a video picture of the open page", Settings › Plugins lists it under **Details**, and its row lists the label as "page recording". PenLab refuses page capture to a plugin without it. A capability without a valid `id` or `label` is dropped like any other, and then page capture is refused, so copy the line above. An older PenLab ignores the kind.

### `recogniser`

Only `id` and `label` are read. PenLab lists it in Settings as "recogniser (not used yet)" and does nothing else with it: there is no host support yet, so declaring one has no effect.

### `media`

A plugin that records or plays media in step with the user's writing. It has its own page, [media](media.md), which also lists the extra fields `placement`, `screen` and `startActivity`.

## Icons

`icon` is optional on `pageAction`, `screen` and `media`. It names a drawable in your own app, either as `"@drawable/ic_count"` or as the bare name `"ic_count"`.

- The name must match `[a-z][a-z0-9_]{0,127}`: lower-case letters, digits and underscores, starting with a letter. `@mipmap/...`, upper-case names and anything with a slash are rejected.
- An invalid or missing icon is dropped silently. The capability stays and PenLab draws a built-in icon instead.
- PenLab loads the drawable from your package while it scans (not while drawing menus), renders it at its intrinsic size, scaled down so the long side is at most 96 px, and tints it with PenLab's accent colour. Use a single-colour vector drawable (24 dp is a good size); colours inside the drawable are replaced by the tint and only its shape (alpha) matters.
- If you do not supply an icon, the fallback depends on the menu and sometimes on keywords in your label and id, so supply one. See [capabilities](capabilities.md#icons-and-menu-entries).

!!! tip "Keep the icon when you shrink resources"
    PenLab looks the drawable up by name at run time, and nothing in your code mentions it. If you build with resource shrinking (`isShrinkResources = true`), protect it with a keep file, for example `res/raw/keep.xml` containing `<resources xmlns:tools="http://schemas.android.com/tools" tools:keep="@drawable/ic_*" />`. The sample plugin does not shrink, so this is not exercised there.

## What is lenient and what is not

PenLab is strict about the plugin as a whole and lenient about single capabilities, so that a newer plugin still loads on an older PenLab and just gets less.

| Situation | Result |
|---|---|
| Whole file is not valid JSON | Plugin rejected |
| `id` missing, empty or outside the allowed characters | Plugin rejected |
| `name` missing or blank | Plugin rejected |
| `apiVersion` missing | Plugin rejected |
| `apiVersion` is not 2 | Plugin rejected |
| Unknown `kind` | That capability ignored |
| Capability without a valid `id` or `label` | That capability ignored |
| Capability that is not a JSON object | That capability ignored |
| Invalid `selection` (page action) or `placement` (screen) | That capability ignored |
| Screen without `activity` | That capability ignored |
| Unknown `inputs` name | That name ignored |
| Invalid `icon` | Icon ignored |
| Unknown `placement` of a `media` capability | Default placement (`moreMenu`) |
| `settings` that is not one of the plugin's screens | `settings` ignored |
| Duplicate `kind` and `id` | First one wins |
| Unknown keys anywhere | Ignored |

A rejected plugin still appears in **Settings › Plugins**, with its switch disabled, and the reason after the words "Cannot be used:".

## Error messages

| Message in Settings › Plugins | Cause |
|---|---|
| Cannot be used: no dev.penlab.plugin.manifest meta-data | The service has no `<meta-data>` with that name, or its `android:resource` is missing. |
| Cannot be used: the manifest could not be read | The raw resource could not be opened, or it is larger than 256 KB. |
| Cannot be used: the manifest is not valid JSON | Parse error (trailing commas and comments are not JSON). |
| Cannot be used: the plugin id is missing or not plain text | `id` is empty or has characters outside `A-Za-z0-9._-`, or is longer than 128 characters. |
| Cannot be used: the plugin has no name | `name` is missing or blank. |
| Cannot be used: no apiVersion | The key is absent. |
| Cannot be used: needs bridge API 3, this PenLab speaks 2 | `apiVersion` differs from the one PenLab speaks (the numbers in the message vary). |

PenLab's behaviour is covered by `ExternalManifestTest` in the repository's `app/src/test` folder, which you can read for more edge cases.

## Checklist

- [ ] The service is `exported="true"`, has the `dev.penlab.PLUGIN` action and the `dev.penlab.plugin.manifest` meta-data.
- [ ] `id` is yours, plain ASCII, and different from every other plugin you have installed (and from the sample's).
- [ ] `apiVersion` is `2`.
- [ ] Every `screen` activity exists, is exported and, if its name is relative, matches your `applicationId`.
- [ ] Capability ids are unique across kinds.
- [ ] Icons are lower-case drawable names and are not stripped from release builds.
- [ ] `permissions` lists what you really use.
