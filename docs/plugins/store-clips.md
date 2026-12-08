# Example clips on a plugin's page (proposal)

Status: **proposal**, not implemented. The player exists (`LoopingClip` in `app/.../ui/ClipPlayer.kt`);
the listing field, the index script and the store page do not yet.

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
(`LISTING_KEYS`), so a listing with `clips` fails the release until it does. It would check the
limits above (size, no audio stream, duration via ffprobe if available), publish the files as
release assets `<module>-clip-<n>.mp4` / `.webp`, and write into the entry's `store` object:

```json
"clips": [{"url": "https://github.com/penlab-app/plugins/releases/download/<tag>/<module>-clip-1.mp4",
           "poster": "https://github.com/penlab-app/plugins/releases/download/<tag>/<module>-clip-1.webp",
           "width": 960, "height": 600, "bytes": 412345, "sha256": "<hex>", "caption": "..."}]
```

Older PenLab versions ignore the unknown field, as they ignore `store`.

## In PenLab

- **Reading.** `CatalogListingReader` reads `clips` like `screenshots`: at most 4, each `url` and
  `poster` must pass `UrlPolicy.allowsListed`, width and height in range, a bad entry is dropped
  and the rest kept.
- **Fetching.** Only when the plugin's page is open, with the catalog's own downloader (address
  rule, redirects checked by hand, `bytes` and `sha256` checked, 1.5 MB cap), into the app's cache.
  Posters first; a clip only once its poster is on screen. `MediaPlayer` never gets a URL.
- **Showing.** In the screenshot strip, the clip comes first:

  ```kotlin
  LoopingClip(
    clips = listOf(ClipSource.LocalFile(downloadedFile)),
    poster = posterBitmap,             // shown until the first frame, and alone with motion off
    contentDescription = clip.caption, // the strip's pictures are announced by caption
    modifier = Modifier.height(StripHeight).aspectRatio(clip.width / clip.height.toFloat()),
  )
  ```

  `still` defaults to `!Motion.enabled`. The player is created when the clip enters the
  composition and released when it leaves; a strip of several clips plays only the one in view.
- **Privacy.** One anonymous GET per poster and per clip shown, like the screenshots; the
  privacy line in `publishing.md` would say "pictures and clips".

## Making the clips

The tool clips are made with the debug demo player (`tools/demos/`). Plugin clips are recorded
on a device with the plugin installed, in a throwaway notebook filled with synthetic handwriting
(`DemoNotebookWriter` writes one), never with anyone's real notes, and with no sound.
