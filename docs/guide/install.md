# Install PenLab

How to put PenLab on your tablet from the GitHub release, or with Obtainium, and what to expect on the first run.

PenLab is not in an app store. You install it from an APK file, and Android asks you to confirm a few things the first time. This is normal for apps installed outside a store.

!!! note "What you need"
    An Android tablet running **Android 11 or newer**. A stylus is strongly recommended. Without one you can still write: PenLab turns on **Draw with finger** by itself on a device where it has never seen a pen (see [Writing](writing.md)).

## Option 1: the GitHub release

1. On the tablet, open the [latest release](https://github.com/penlab-app/penlab/releases/latest).
2. Under **Assets**, tap the file that ends in `.apk` (for example `penlab-0.1.1.apk`). Your browser downloads it.
3. Open the downloaded file from the browser's download notice or from your **Files** app.
4. Follow the prompts below, then tap **Install**.

Every release also lists a SHA-256 checksum in its notes. You can compare it with the file you downloaded if you want to check the download.

### "Install unknown apps"

The first time, Android says it will not install apps from the app you used (your browser or Files). This is a switch you turn on once for that app.

1. In the prompt, tap **Settings**.
2. Switch on **Allow from this source** (the wording differs a little between devices).
3. Go back and tap **Install**.

You can switch it off again afterwards. It only matters while you install.

### Play Protect: "App scan recommended"

Google Play Protect may show a screen titled **App scan recommended**. It appears for apps that did not come from the Play Store. To install without sending the file to Google:

1. Tap **More details**.
2. Tap **Install without scanning**.

The other choice on that screen, **Scan app**, uploads the APK to Google for checking. PenLab does not need it. Pick whichever you are comfortable with.

On some devices Android then asks for your **fingerprint or PIN** to confirm the install. That is Android protecting your tablet, not PenLab.

## Option 2: Obtainium

[Obtainium](https://obtainium.imranr.dev/) is a free app that installs apps straight from their GitHub releases and tells you when a new version is out.

1. Install Obtainium (see its own page for how).
2. In Obtainium, tap **Add App**.
3. Paste this address: `https://github.com/penlab-app/penlab`
4. Tap **Add**, then install PenLab from the list.

Obtainium and PenLab agree on version numbers, so Obtainium offers an update exactly when a newer release exists. See [Updates and bug reports](updates.md) for more.

## The first run

When you open PenLab for the first time, with no notebooks yet, a **Welcome to PenLab** sheet appears. It lets you choose:

- **App theme**: **Light**, **Dark** or **System**.
- **Accent look**: **Blueprint** (cool slate and cobalt) or **Copper** (warm stone and clay).
- **Paper**: **Light paper** or **Dark paper**. PDF pages always stay white.

The choices recolour the app behind the sheet as you tap, and you can change all of them later in **Settings**. Then:

- **Start writing** creates a notebook called *Untitled* (dotted A4, portrait) and opens it.
- **Import a PDF** lets you pick a PDF to write on.
- **Skip** closes the sheet.

You can show the sheet again from the library with **Settings › Help & feedback › Welcome guide**. That entry only appears while you are in the library, not inside a notebook.

### Where your notebooks are kept

PenLab can keep your notebooks in one of two places. You can see which one is active in **Settings › Storage**.

| Where | What it means |
|---|---|
| **Documents/PenLab** (shared storage) | Your notebooks are ordinary folders in the tablet's **Documents** folder. They **survive uninstalling and reinstalling** PenLab. |
| **App storage** | Notebooks are in PenLab's private space. They are **deleted if you uninstall PenLab**. |

Shared storage needs Android's **All files access** permission. Until you give it, PenLab uses app storage and shows a note above your notebooks:

> Keep your notes safe: store them in Documents/PenLab so they survive reinstalling the app.

- Tap **Allow** (or **Settings › Storage › Allow access**). Android opens a page where you switch on **All files access** for PenLab. Android's wording differs between devices.
- Tap **Not now** to hide the note. It only stays hidden until you next open the app.

When you grant the permission, PenLab moves the notebooks that were in app storage into **Documents/PenLab** by itself, one at a time, and tells you how many it moved. It does this while you are in the library, not while a notebook is open. If anything goes wrong it stops and leaves the rest where they are; it tries again the next time.

!!! tip "After reinstalling"
    Android forgets the **All files access** permission when you uninstall. After you reinstall, switch it on again. Your old notebooks in **Documents/PenLab** then appear in the library.

!!! warning "Back up what matters"
    Shared storage protects you from losing notebooks when you reinstall. It does not protect you if you lose or reset the tablet. Copy **Documents/PenLab** somewhere else from time to time, or use **Export PDF** (see [PDFs](pdf.md)).
