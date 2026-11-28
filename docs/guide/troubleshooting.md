# Troubleshooting

Practical fixes for the problems people most often meet, grouped by what you see.

If your problem is not here, send a report from **Settings › Help & feedback › Bug / idea** (see [Updates and bug reports](updates.md)).

## Installing and updating

### Android says the update or install conflicts, or "App not installed"

Android only lets an app be updated by a file signed with **the same key**. Official releases from GitHub are all signed with the PenLab key. A copy that someone built on their own computer is signed with a different key, so Android refuses to put one over the other. The exact message depends on your Android version.

What to do:

1. **Do not uninstall yet.** First open **Settings › Storage**.
    - If it says **Documents/PenLab** and **Active**, your notebooks are safe in the tablet's Documents folder and survive an uninstall.
    - If it says **App storage**, uninstalling **deletes your notebooks**. Use **Export PDF** on anything you need first, or switch on **All files access** (see below) and let PenLab move them.
2. If you are sure your notebooks are in **Documents/PenLab**, uninstall PenLab, install the official release, and switch **All files access** on again. Your notebooks reappear.

### **Check for updates** says "Couldn't check (no internet?)"

PenLab could not reach GitHub. Check that the tablet is online and try again. If GitHub is slow or limiting requests, wait a few minutes. You can also download the APK from the [releases page](https://github.com/penlab-app/penlab/releases/latest) yourself.

### "Download failed. Try again."

The download stopped part-way. Tap **Install the update** again.

### The update did not install after I allowed "Install unknown apps"

After you switch the permission on, go back to PenLab (use the Back button, not Home). PenLab carries on by itself when you return. If nothing happens, tap **Install the update** again.

### Play Protect shows "App scan recommended"

This is normal for apps installed from a file. See [Install PenLab](install.md#play-protect-app-scan-recommended).

## Notebooks and storage

### My notebooks are gone after reinstalling

Android forgets the **All files access** permission when an app is uninstalled. Until you give it back, PenLab only looks in its private storage, which is empty after a reinstall.

Open **Settings › Storage › Allow access**, switch on **All files access** for PenLab, and go back. The notebooks in **Documents/PenLab** appear in the library.

If they do not, check with a file app that the **Documents/PenLab** folder still exists. Notebooks that were only ever in app storage are deleted with the app and cannot be recovered.

### "Couldn't open the settings page"

Some devices do not open the right Android page. Open Android's own **Settings › Apps › PenLab** (on many devices: **Special app access › All files access**), find PenLab and switch it on.

### PenLab says it moved notebooks, or "kept as a separate copy"

When you grant **All files access**, PenLab moves the notebooks from app storage into **Documents/PenLab**. If a *different* notebook with the same internal id is already in **Documents/PenLab** (for example, from an old install), PenLab never overwrites it: the incoming notebook is kept as a separate copy. Nothing is lost.

If the move stops with an error, the notebooks that were not moved are untouched, and PenLab tries again the next time you open the library.

### I deleted a notebook by mistake

Tap **Undo** in the message that appears, or open **Settings › Storage › Trash** and tap **Restore**. See [Notebooks](notebooks.md#delete-trash-and-restore). Once you use **Delete permanently** or **Empty trash**, it is gone.

## Writing

### I opened a big notebook and the pen did nothing for a moment

While a notebook is loading, the pen waits, so ink you write cannot be lost by the load. It usually takes a fraction of a second, up to about a second for a very large notebook. Fingers can still scroll the page. Then writing works.

### My fingers do not move the page while I write

This is **palm rejection** at work. While the pen is near the screen, and for a quarter of a second after it lifts, finger touches on the page are ignored. Lift the pen away from the screen and your fingers work again.

### My finger draws instead of moving the page (or the other way round)

Check **Settings › Writing & input › Draw with finger**. It is on from the start on a tablet where PenLab has never seen a pen, and PenLab turns it off the first time it sees a pen. Your own choice always wins.

### I cannot zoom or turn the page

Zoom or rotation may be **locked**. A small padlock shows next to the zoom number. Tap the zoom number and unlock **Zoom** or **Rotation**.

### The pen draws, but the side button does not erase

PenLab erases when the pen reports a standard side button, or an eraser end. Some pens or tablets report them differently, and then PenLab cannot see the button. Use the **Eraser** tool on the toolbar instead.

### My stylus is treated like a finger

Some simple capacitive styluses look like a finger to the tablet. Their strokes then do not draw while **Draw with finger** is off. Switch **Draw with finger** on. You will not get pressure with this kind of pen. Palm rejection also works best with a stylus that the tablet recognises.

### The ink feels like it runs at 60 Hz, not 120 Hz

PenLab asks Android for the fastest display mode the tablet has at its current resolution, so it can run at 120 Hz on tablets that support it. Android can still lower the rate itself. Battery saver and some "adaptive" or "smooth" refresh settings do this. If the ink feels less smooth than before, turn off battery saver and check the tablet's display settings for the refresh rate.

### **Fill** says "Nothing to fill there"

Tap **inside** an outline that is **closed** and fits on the screen. If the line has a gap, close it first. Dashed outlines work if their gaps are small.

### My toolbar has lost buttons, or is somewhere odd

- In **Settings › Toolbar**, **Customise toolbar items** shows and hides items. **Reset toolbar** puts everything back and docks the bar at the top.
- If the bar looks short, it may be **collapsed**: tap the collapse/expand button on it.
- In **Present mode** the toolbar is hidden on purpose. Use the pencil button at the bottom right.

## Search

### Search finds nothing

- The first time, PenLab needs the internet once to download the handwriting model. If it says "The handwriting model could not be downloaded (needs the internet once)", connect and write or open the notebook again.
- The model reads **English** handwriting.
- A notebook must be read first. Wait for "Reading your handwriting…" to finish. The library also reads unopened notebooks in the background; it says how far it has got.
- Drawings and very tall or long flat strokes are not read, and neither are highlighter strokes or ink on hidden layers.

## PDFs and export

### The file picker cannot find my PDF

PenLab uses Android's own file picker. Open the picker's side menu and look in **Downloads**, **Drive**, or the folder where the file is. If a file does not appear in one place, try the other. You can also open the PDF from your **Files** or **Drive** app and choose **Open with PenLab**, or **Share** it to PenLab.

### "could not be read by the PDF importer"

The file is damaged, protected with a password, or not really a PDF. Open it in another app to check, then try a fresh copy.

### Export says "Export failed", or never finishes

PenLab needs to stay open while it prepares the PDF ("stay in PenLab until it's ready"). Do not switch apps. A very large notebook takes longer. Try again, and if it keeps failing, send a **Bug** report and say how big the notebook is.

### My exported PDF has white paper but I wanted dark

For a dark-paper notebook PenLab asks which look you want when you start the export: **Light paper** or **Dark page**. Export again and choose **Dark page**. PDF notebooks always export on white pages.

### Ink is missing from the exported PDF

Ink on **hidden layers** is left out of exports. Show the layer (**Layers**, eye button) and export again.

## Projector

### The projector shows the toolbar and menus

Use **Projector view** (**⋮ › Projector view**), which shows only the page on the projector while the tablet keeps its tools. **Present mode** is the other way: it hides the tools on the tablet itself, so a mirrored projector shows only the page.

### There is no **Projector view** entry

It only appears while the tablet sees a second display. Check the cable or connection, then open the menu again.

### A floating pen shortcut shows on the projector

Some tablet makers add their own floating pen button. If it appears on the projector, switch it off in the tablet's own pen settings.

## Plugins

### A plugin is not in **Settings › Plugins**

- Check that the plugin app is installed. Close and reopen **Settings**; PenLab looks again each time.
- A plugin from another developer shows as **Not verified** and is **off** until you switch it on.
- If the row says "Cannot be used", the reason is written next to it, for example a plugin made for a different plugin version.

### A plugin stopped working

If the row says "Stopped working: off until PenLab restarts", tap **Try again**.
