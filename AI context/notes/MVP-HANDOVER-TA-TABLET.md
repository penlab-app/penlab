# PenLab MVP: putting it on a TA's own tablet (Mon 30 Nov 2026)

Her tablet (from a photo of its About screen): **Lenovo ThinkTab X11 Gen 1** (TB353ZU), Snapdragon 7s Gen 3,
8 GB RAM, **Lenovo ZUI 18 / Android 16**. Not Samsung: no S Pen, no Air command. PenLab uses only standard
Android stylus APIs (see the production plan's compatibility audit), so her Lenovo pen should work, but nobody
has tested it on that hardware yet: that is the first thing to check.

What she gets: **PenLab only**. No Claude AI plugin, no Lecture recording (those are the owner's). AI for her
later would be the AI plugin in Gemini mode with her own free key, if the owner decides so.

## 1. Install (10 min, with her tablet in hand)

1. Send her the APK (WhatsApp/Drive), or once releases exist: the GitHub release link. It must be a build signed
   with the shared PenLab key (`CN=PenLab`), or later updates will not install over it.
2. She opens the APK. Android asks to allow "Install unknown apps" for WhatsApp/Files: allow, then Install.
3. **Google Play Protect** may say "App scan recommended". Tap **More details → Install anyway** (or "Scan app",
   which uploads the APK to Google; it is open source, so either is fine). This appears on every sideload.
4. Open PenLab: Welcome sheet → pick look and paper → Start writing.
5. Tap **Allow** on "Keep your notes safe…" and switch on All files access: her notes then live in
   `Documents/PenLab` and survive reinstalling.

## 2. Five-minute hardware check on her Lenovo (only a person can do these)

| # | Do | Should happen |
|---|---|---|
| L1 | Write with her pen, light and heavy. | Smooth ink, pressure changes width, no lag. |
| L2 | Rest the palm on the screen while writing. | Palm draws nothing; fingers scroll/zoom. |
| L3 | Press the pen's side button and stroke. | Erases (if her pen reports a standard barrel button). If not, note it. |
| L4 | Two-finger tap / three-finger tap. | Undo / redo. |
| L5 | Turn the tablet portrait ↔ landscape with a notebook open. | Page refits; nothing lost. |
| L6 | Connect to the projector (cable or wireless), File ⋮ → Present mode. | Only the page shows on the projector. |
| L7 | Lenovo's own floating pen icon (in Omar's projector photo). | If it shows on the projector, turn it off: Settings → Pen & keyboard → floating/pen shortcut. |
| L8 | Import a PDF sheet, write on it, File ⋮ → Export PDF. | PDF opens elsewhere with her ink. |
| L9 | File ⋮ → Bug / idea → write "test" → Send → WhatsApp → the developer. | The message arrives with app version and device. |

## 3. Bug → fix → update loop

1. **She reports**: File ⋮ (or Settings) → Bug / idea → Send → picks WhatsApp/email to Akram or Omar.
   The message carries app version (`1.0.N (hash)`), device and Android version. A copy stays in
   `Android/data/dev.penlab.app/files/requests.md` on her tablet.
2. **We fix** on `ui/redesign`, tests + tablet QA as usual, commit, push.
3. **We publish**: `tools/release.sh "what changed"` (needs the shared key; makes tag `v1.0.<count>` on the public
   repo with the APK). Owner's OK before the first release.
4. **She updates**: Settings → Updates → Check for updates → Install the update → Android's installer
   (first time: allow "Install unknown apps" for PenLab; PenLab continues the install by itself when she comes back).

Version numbers: `versionCode` = commits on the branch, so a build from an older branch is a downgrade
(`adb install -r -d` for developers; her updater only ever offers newer).

## 4. Plugins by hand (no adb)

Settings → Plugins → **Install a plugin from a file** → pick the plugin's `.apk` (sent on WhatsApp/Drive) →
Android's installer. The plugin then appears in the same list with its switch. Private plugin APKs are never put on
the public release.

## 5. Tested on the owner's Tab S9 (28 Nov, throwaway `dev.penlab.app.fresh` copy)

First run (welcome, write, reopen), All files access grant (own `Documents/PenLab.fresh`), portrait and rotation
refit, Bug/idea Send → share sheet, update check (no release yet), plugin pick → unknown-apps switch → installer →
Play Protect, PDF import → write → export (2-page A4 with ink), Present mode (write, exit restores view), lasso edge
scroll on pages and endless canvas. **Not tested**: a real update download (needs a published release), her pen.
