# Example clips on a plugin's page

Status: **PenLab reads and shows clips** (from 0.1.7). The plugins repository's `make-index.py` still has to
learn the `clips` listing key before any listing can use it.

A plugin's page in **Get plugins** can show short example clips next to its screenshots: silent,
looping, a few seconds each, like the tool demos in the toolbar. They are pictures of the plugin
at work, recorded by its authors.

## In the plugin's folder (plugins repository)

```text
<module>/store/listing.json      "clips": [{"file": "lasso-to-latex.mp4", "poster": "lasso-to-latex.webp", "caption": "Lasso a formula, get LaTeX"}]
<module>/store/clips/*.mp4       H.264, no audio track, at most 1280 x 800, at most 10 s, at most 1.5 MB each
<module>/store/clips/*.webp      a poster frame per clip (the finished result), same size
```

`make-index.py` must learn the new key first: it rejects unknown listing keys
(`LISTING_KEYS`), so a listing with `clips` fails the release until it does. It should check the
limits above (size, no audio stream, duration via ffprobe if available), publish the files as
release assets `<module>-clip-<n>.mp4` / `.webp`, and write into the entry's `store` object:

```json
"clips": [{"url": "https://github.com/penlab-app/plugins/releases/download/<tag>/<module>-clip-1.mp4",
           "poster": "https://github.com/penlab-app/plugins/releases/download/<tag>/<module>-clip-1.webp",
           "width": 960, "height": 600, "bytes": 412345, "sha256": "<hex>", "caption": "..."}]
```

Older PenLab versions ignore the unknown field, as they ignore `store`.

## In PenLab (implemented)

- **Reading** (`CatalogListing.kt`). `clips` is read like `screenshots`: at most 4 entries; `url` and `poster`
  must pass `UrlPolicy.allowsListed`; the size at most 1280 x 800 either way round; `bytes` 1 to 1.5 MB;
  `sha256` 64 hex digits. A bad entry is dropped and the rest kept.
- **Fetching** (`CatalogDownloader.downloadClip`, `CatalogController.loadClip`). Posters are store pictures. A
  clip is fetched only once its poster is on screen, it is the clip most in view, and motion is on. It uses the
  catalog's own downloader (address rule, redirects checked by hand), reads at most `bytes`, and keeps the file
  (named by its SHA-256, in the app's cache, the last 4 kept) only when size and SHA-256 match exactly; a file
  from an earlier visit is hashed again before use. `MediaPlayer` never gets a URL.
- **Showing** (`ui/store/StoreClips.kt`). Clips come first in the screenshot strip, each a `LoopingClip`: muted,
  looping, the poster until the first frame. Only the clip most in view (at least half on screen) plays, and none
  while PenLab is in the background; the player exists only while its clip plays. Reduced motion (PenLab's
  animation setting Off, or Android's "Remove animations") shows only posters and downloads no clip. TalkBack
  reads the caption, or "<plugin>, example clip n of m".
- **Privacy.** One anonymous GET per poster and per clip shown, like the screenshots (see `publishing.md`).

## Making the clips

The tool clips are made with the debug demo player (`tools/demos/`). Plugin clips are recorded
on a device with the plugin installed, in a throwaway notebook filled with synthetic handwriting
(`DemoNotebookWriter` writes one), never with anyone's real notes, and with no sound.
