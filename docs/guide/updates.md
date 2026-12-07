# Updates and bug reports

How to get new versions of PenLab, what the version numbers mean, and how to tell the developers about a problem.

## Update from inside PenLab

1. Open **Settings › Updates**.
2. Tap **Check for updates**. PenLab asks GitHub for the newest release.
3. The row then says one of:
    - **Up to date: PenLab 0.1.2**
    - **v0.2.0 is available (you have 0.1.2)**, and the button becomes **Install the update**.
    - **No updates published yet.**
    - **Couldn't check (no internet?).**
4. Tap **Install the update**. PenLab downloads the new APK (you see the percentage) and hands it to Android's own installer.
5. Android asks you to confirm. Tap **Update** or **Install**.

PenLab saves the page you have open before the installer starts, because installing stops the app. Your notebooks are not touched by an update.

### The first time: "Install unknown apps"

The first time you update this way, Android needs permission for PenLab to install apps. PenLab opens that Android switch for you and says:

> Allow “Install unknown apps” for PenLab, then come back: the install continues.

Switch it on, then go back to PenLab. **The install continues by itself**; you do not have to tap anything again.

### Automatic check

About once a day, when you open the app, PenLab looks for a newer release and tells you with a message that has an **Install** action. Each release is announced once. Switch this off with **Settings › Updates › Check for updates automatically**.

### What PenLab sends

Both the automatic check and **Check for updates** make one anonymous request to GitHub's public release list. Nothing about you or your notes is sent. This and the one-time handwriting model download are the only network use in the app.

!!! note "Only real releases"
    The updater follows GitHub's **latest** release. Pre-release versions (those with a dash, such as `0.2.0-beta.1`) are not offered by **Check for updates**.

## Update with Obtainium

If you installed with [Obtainium](install.md#option-2-obtainium), it checks for you and shows an **Update** button when a new release exists. Both Obtainium and PenLab compare the same version numbers, so they agree.

## Version numbers

PenLab uses **semantic versions**: `MAJOR.MINOR.PATCH`, for example `0.1.2`.

- **PATCH** (the last number) goes up for fixes.
- **MINOR** goes up when features are added.
- **MAJOR** goes up for big changes.
- A version that starts with **0** (like `0.1.2`) means **early**: it works and the developers use it, but things can still change.
- A dash adds a pre-release label: `0.2.0-beta.1` comes *before* `0.2.0`.

The version you are running is shown under **Settings › Updates** ("PenLab 0.1.2"). A build made by a developer between releases looks like `0.1.2+3.abc1234`: the part after the `+` says how many changes came after the release and is ignored when versions are compared.

!!! warning "Updates must be signed by the same key"
    Android only lets an app be updated by a file signed with the same key. Official releases are all signed with the PenLab key, so they update each other. A copy someone built themselves is signed differently and cannot be updated over an official one (or the other way round). See [Troubleshooting](troubleshooting.md).

## Report a bug or an idea

You can tell the developers what went wrong, or what you would like, from inside PenLab.

1. Open **Bug / idea**. It is in the **⋮** menu inside a notebook, and in **Settings › Help & feedback**.
2. Choose **Bug** or **Feature**.
3. Describe it in your own words. The prompt reads "What went wrong?" for a bug, or "What should it do?" for a feature.
4. Tap **Send**.

**Send** does two things:

- It keeps a copy of your note on the tablet, in a list you can see in the same dialog under **Your list**.
- It opens Android's **share sheet** ("Send to the PenLab developers") with a ready-made message. Pick an email or chat app to send it. Nothing is sent until you choose an app and send it there.

The message contains what you wrote, the **location** (where in the app you were, which includes the **title of the notebook you had open**), the **app version**, your **device** model and your **Android version**. Nothing else. Read it before you send. Most email and chat apps let you edit the text first.

!!! tip "Good reports are specific"
    Say what you did, what you expected and what happened. "The eraser misses thin lines on dotted paper, page 2" is much easier to fix than "the eraser is bad".

The copy on the tablet is a plain text file, `requests.md`, in PenLab's own folder (`Android/data/dev.penlab.app/files`). Recent versions of Android hide that folder from most file apps, so the **Your list** section of the dialog is the easy way to read it.
