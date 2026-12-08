# Plugins

Plugins add extra features to PenLab. They are separate apps, and you decide which ones are on.
{ .pl-lede }

PenLab on its own is complete: pen, pages, PDF, search and export all work with no plugins. A plugin can add things such as an extra button, a new screen, or the ability to import another file format.

<!-- Drawing: a plugin is a separate app that PenLab finds by itself. Two versions: wide, and a tall one shown on phones.
     The lines draw in once, within about a second (penlab.css .pl-draw / .pl-fade). -->
<figure class="pl-asm">
<svg class="pl-asm-wide" viewBox="0 0 1000 392" role="img" aria-labelledby="pl-asm-t"><title id="pl-asm-t">Drawing: a plugin is a separate app. Sample plugin, which adds Word count and Hello screen, slides toward PenLab, which finds it by itself and lists it in Settings › Plugins.</title>
<g class="pl-fade" style="--d:0s"><rect class="ln" x="30" y="40" width="400" height="300" rx="16"/><rect class="ln soft" x="48" y="58" width="364" height="264" rx="6"/><rect class="ln" x="130" y="76" width="200" height="28" rx="14"/><circle class="dot" cx="156" cy="90" r="6"/><circle class="ln" cx="178" cy="90" r="6"/><circle class="ln" cx="200" cy="90" r="6"/><line class="ln soft" x1="90" y1="160" x2="300" y2="160"/><line class="ln soft" x1="90" y1="200" x2="360" y2="200"/><line class="ln soft" x1="90" y1="240" x2="340" y2="240"/><line class="ln soft" x1="90" y1="280" x2="380" y2="280"/></g>
<text class="t1 pl-fade" x="230" y="378" text-anchor="middle" style="--d:.1s">PenLab</text>
<g class="pl-fade" style="--d:.25s"><rect class="ln box" x="650" y="96" width="320" height="196" rx="16"/><g transform="translate(678 124) scale(1.6667)" class="pz" fill="none" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M15.39 4.39a1 1 0 0 0 1.68-.474 2.5 2.5 0 1 1 3.014 3.015 1 1 0 0 0-.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1-1.68-.474 2.5 2.5 0 1 0-3.014 3.015 1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1-3.414 0L8.61 19.61a1 1 0 0 0-1.68.474 2.5 2.5 0 1 1-3.014-3.015 1 1 0 0 0 .474-1.68l-1.683-1.682a2.414 2.414 0 0 1 0-3.414L4.39 8.61a1 1 0 0 1 1.68.474 2.5 2.5 0 1 0 3.014-3.015 1 1 0 0 1-.474-1.68l1.683-1.682a2.414 2.414 0 0 1 3.414 0z"/></g><text class="t2" x="734" y="152">Sample plugin</text><text class="mono" x="678" y="204">ADDS</text><rect class="ln chip" x="678" y="218" width="130" height="34" rx="2"/><text class="chiptxt" x="743" y="240" text-anchor="middle">Word count</text><rect class="ln chip" x="820" y="218" width="130" height="34" rx="2"/><text class="chiptxt" x="885" y="240" text-anchor="middle">Hello screen</text></g>
<text class="t1 pl-fade" x="810" y="378" text-anchor="middle" style="--d:.35s">A separate app</text>
<line class="pl-draw asm" pathLength="1" x1="640" y1="194" x2="446" y2="194" style="--d:.4s"/>
<polygon class="pl-fade arr" points="432,194 460,184 460,204" style="--d:.9s"/>
<text class="mono pl-fade" x="543" y="170" text-anchor="middle" style="--d:.95s">FOUND BY ITSELF</text>
<text class="mono pl-fade" x="543" y="226" text-anchor="middle" style="--d:1s">SETTINGS › PLUGINS</text>
</svg>
<svg class="pl-asm-tall" viewBox="0 0 520 780" role="img" aria-labelledby="pl-asm-t2"><title id="pl-asm-t2">Drawing: a plugin is a separate app. Sample plugin, which adds Word count and Hello screen, slides toward PenLab, which finds it by itself and lists it in Settings › Plugins.</title>
<g class="pl-fade" style="--d:0s"><rect class="ln" x="60" y="20" width="400" height="280" rx="16"/><rect class="ln soft" x="78" y="38" width="364" height="244" rx="6"/><rect class="ln" x="160" y="56" width="200" height="28" rx="14"/><circle class="dot" cx="186" cy="70" r="6"/><circle class="ln" cx="208" cy="70" r="6"/><circle class="ln" cx="230" cy="70" r="6"/><line class="ln soft" x1="120" y1="140" x2="330" y2="140"/><line class="ln soft" x1="120" y1="180" x2="390" y2="180"/><line class="ln soft" x1="120" y1="220" x2="370" y2="220"/><line class="ln soft" x1="120" y1="260" x2="400" y2="260"/></g>
<text class="t1 pl-fade" x="260" y="342" text-anchor="middle" style="--d:.1s">PenLab</text>
<line class="pl-draw asm" pathLength="1" x1="150" y1="532" x2="150" y2="384" style="--d:.4s"/>
<polygon class="pl-fade arr" points="150,370 140,398 160,398" style="--d:.9s"/>
<text class="mono pl-fade" x="176" y="446" style="--d:.95s">FOUND BY ITSELF</text>
<text class="mono pl-fade" x="176" y="478" style="--d:1s">SETTINGS › PLUGINS</text>
<g class="pl-fade" style="--d:.25s"><rect class="ln box" x="60" y="544" width="400" height="190" rx="16"/><g transform="translate(88 570) scale(1.6667)" class="pz" fill="none" stroke-width="1.75" stroke-linecap="round" stroke-linejoin="round"><path d="M15.39 4.39a1 1 0 0 0 1.68-.474 2.5 2.5 0 1 1 3.014 3.015 1 1 0 0 0-.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1-1.68-.474 2.5 2.5 0 1 0-3.014 3.015 1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1-3.414 0L8.61 19.61a1 1 0 0 0-1.68.474 2.5 2.5 0 1 1-3.014-3.015 1 1 0 0 0 .474-1.68l-1.683-1.682a2.414 2.414 0 0 1 0-3.414L4.39 8.61a1 1 0 0 1 1.68.474 2.5 2.5 0 1 0 3.014-3.015 1 1 0 0 1-.474-1.68l1.683-1.682a2.414 2.414 0 0 1 3.414 0z"/></g><text class="t2" x="144" y="602">Sample plugin</text><text class="mono" x="88" y="652">ADDS</text><rect class="ln chip" x="88" y="668" width="168" height="42" rx="2"/><text class="chiptxt" x="172" y="696" text-anchor="middle">Word count</text><rect class="ln chip" x="268" y="668" width="168" height="42" rx="2"/><text class="chiptxt" x="352" y="696" text-anchor="middle">Hello screen</text></g>
<text class="t1 pl-fade" x="260" y="772" text-anchor="middle" style="--d:.35s">A separate app</text>
</svg>
</figure>

## What a plugin is

A plugin is a small Android app of its own. It does not change PenLab. When you install one, PenLab finds it by itself and lists it in **Settings › Plugins**. If you uninstall the plugin app, its entries disappear. Anything a plugin already put on your page, such as text or a picture, stays as ordinary page content.

If a plugin crashes or takes too long, PenLab switches it off for that session and shows one message. PenLab itself keeps running.

## Settings › Plugins

Open **Settings** and scroll to **Plugins**. If there are none, it says "No plugins installed yet. Get plugins below, or install one from a file; PenLab finds it by itself and lists it here." Under the list are **Get plugins** (see below) and **Install a plugin from a file**.

Each plugin has a row with:

- Its **name** and a short line saying what it adds (for example "Adds Word count, Hello screen") and whether it is trusted.
- A **switch** to turn it on or off.
- **Details**, which opens the technical lines: its package name, what it adds, which permissions it says it uses (shown so you can judge it; PenLab does not grant anything extra), and whether it is signed with PenLab's certificate. **Uninstall** is here too.

<figure class="pl-panel" markdown>
![Settings, Plugins: Sample plugin, adds Word count and Hello screen, marked Trusted, with a switch, Details and an Uninstall button](../assets/settings-plugin.webp)
<figcaption>Settings › Plugins in PenLab: one plugin, trusted, switched on.</figcaption>
</figure>

### Trusted and Not verified

<div class="pl-spec" markdown>

| Label | Meaning | At first |
|---|---|---|
| Trusted | Signed with the same certificate as PenLab, so it comes from the PenLab team. | On by itself |
| Not verified <span class="pl-sub">The label reads "Not verified: from another developer".</span> | Signed by someone else. PenLab cannot vouch for it. | Off until you switch it on |

</div>

"Not verified" does not mean a plugin is bad. It means PenLab cannot check who made it. Install plugins from people you trust.

### The consent dialog

The first time you switch on a plugin that is **not trusted**, PenLab asks first. The dialog is titled **Switch on “Name”?** and says which app the plugin comes from and what it can reach: the ink and items you select, or the file you import with it, plus any permissions it declares. Tap **Switch on** to agree. You are only asked once for each plugin. You can switch it off again at any time, without a question.

### If a plugin stops working

A plugin that crashed shows "Stopped working: off until PenLab restarts" and a **Try again** button. Your on/off choice is kept; **Try again** just gives it another go. A plugin made for a different plugin version shows "Cannot be used" with the reason.

## Where plugin features appear

A plugin decides where its features go. Typical places are:

- The **More** panel on the toolbar.
- The **More** menu of the selection bar, when something is selected.
- The **⋮** file menu.
- A button of its own at the right of the top bar.
- A folder's **⋮** menu and the header inside a folder, with the plugin's own icon.

Importers also show up in the library's **Import** menu, which then lists the formats you can bring in.

## When a plugin gives you a result

A result that is new (a picture, a drawing, typed text) lands on the page as a **preview**. It is selected, so you can move, resize or turn it at once, and two buttons sit on its box:

- The **tick** keeps it.
- The **cross** discards it, and the page goes back to how it was.

<div class="pl-demo" id="pl-demo" data-state="preview">
<div class="pl-page" role="img" aria-label="Illustration of a plugin result placed on a page">
<i class="pl-ink" style="top:14%;width:50%"></i><i class="pl-ink" style="top:23%;width:62%"></i><i class="pl-ink" style="top:32%;width:38%"></i>
<div class="pl-pv">
<div class="pl-box"><i style="top:22%;width:70%"></i><i style="top:46%;width:52%"></i><i style="top:70%;width:62%"></i></div>
<span class="pl-h a"></span><span class="pl-h b"></span><span class="pl-h c"></span><span class="pl-h d"></span>
<div class="pl-acts"><button type="button" class="ok" aria-label="Keep the result"><span><svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M20 6 9 17l-5-5"/></svg></span></button><button type="button" class="no" aria-label="Discard the result"><span><svg viewBox="0 0 24 24" aria-hidden="true" focusable="false"><path d="M18 6 6 18"/><path d="m6 6 12 12"/></svg></span></button></div>
</div>
</div>
<div class="pl-demo-foot"><span class="pl-demo-msg" id="pl-demo-msg" aria-live="polite">Try the tick and the cross.</span><span><button type="button" class="pl-demo-reset" id="pl-demo-reset">Reset</button> <span class="pl-tag">Illustration</span></span></div>
</div>

When the result is a new version of something you selected, such as handwriting turned into typed maths, a **Replace handwriting** switch sits beside the tick. It is off by default. Switch it on and the tick also removes the handwriting the result was made from. Undo brings it back. Doing anything else on the page keeps the result as it is.

A plugin can also take a long job off your hands. The plugin's screen closes, and a small pill at the top shows what is being made, a timer and a **stop** button. The keyboard and text boxes work meanwhile. When the work is done, PenLab places the result as a preview. Tap **stop** to cancel.

## Get plugins

The easiest way to add a plugin. PenLab lists the plugins of the PenLab plugins collection (the `penlab-app/plugins` repository on GitHub) and installs one with a tap.

1. Open **Settings › Plugins › Get plugins**. In a notebook, the toolbar's **More** panel also has **Get plugins** while no plugin has put anything there. A large sheet opens over the page.
2. On the left are a **search** field and the **categories** with how many plugins each has (**All** first). Search looks at the names, the one-line descriptions, the categories and what each plugin can do; every word you type must match, in any order. If nothing matches, the sheet says so and offers **Clear search**. In a narrow window the categories become a row of chips under the search field.
3. Each plugin is a card: its icon and download size, its name and category, a few lines about what it adds, the permissions it asks for (two, then "+2" for the rest), and one button:

    | Button | Meaning |
    |---|---|
    | **Get** | Not on the tablet yet. |
    | **Update to 1.0.31** | A newer version is listed. The card shows the first change, "New in 1.0 · ...". |
    | **Settings** | Installed and up to date; opens the plugin's settings (or, for a plugin without any, takes you back to its row in Settings › Plugins). The card says "1.2.31 · installed". |
    | **Open** | Installed and up to date; opens the plugin's own screen. |
    | **Retry** | The last try failed and nothing was installed; the card says why. |

    Tap anywhere else on a card to open the plugin's page: a header with the button, then what it does, **What it can do** as tiles, the **Permissions** it asks for and what each one is used for, **What's new** in this version, screenshots when the plugin has some, and **Details** (version, size, when it last changed, what it needs, licence, publisher, package name). **Publisher** says PenLab only when the plugin is signed with PenLab's own key. **Back** (the arrow, or Android's back gesture) returns to the cards. The words come from the plugin's makers; a plugin listed before pages existed shows its one line only.

4. Tap **Get**. The first time, PenLab explains that Android must allow it to install apps and opens that switch (**Allow from this source**). Switch it on and go back: the install carries on by itself.
5. The button follows each step:
    - It fills up as the plugin downloads and shows the percentage. Tap it, or **Cancel**, to stop.
    - **Checking**: the card opens to show the three checks ticking one by one: the size, the SHA-256 fingerprint and the signing certificate must all be exactly what the list names. If Android cannot read the certificate from the file, that line says "checked after install" instead of a tick.
    - **Installing**: Android shows its own install prompt. Confirm. (Play Protect may also ask, as in [Install PenLab](install.md#play-protect-app-scan-recommended).)
    - If a check fails, the card says **Failed. Nothing installed.** and why, and the button becomes **Retry**.
6. A plugin from the PenLab team (Trusted) is on at once. Any other plugin then shows the usual consent dialog once (see [The consent dialog](#the-consent-dialog)); tap **Switch on**.

**Update** works the same way, without the consent dialog (your choice is kept). Android may install an update without asking again when PenLab installed the first version.

**Several at once.** Tap **Select** at the top, tap the plugins you want (a tap anywhere on a card ticks it; only those not installed or out of date can be picked), then **Install 3 plugins** at the bottom. They download and are checked one after another, with the same checks as one install. Android still asks to confirm each new plugin; that cannot be skipped. A plugin that fails gets **Retry** on its card and the others carry on. At the end one line sums it up ("2 installed, 1 failed"). **Stop** cancels the rest.

If the installed plugin turns out not to be signed with the key the list names, PenLab says so on its card and leaves it **off**. Check it in **Settings › Plugins** before switching it on.

While the list loads, grey cards show where the plugins will be. If it cannot be loaded (no internet, GitHub down, or the collection has not published a list yet), the sheet says so with **Try again**, next to an **Install from a file** tile. If the list is in a newer format than your PenLab reads, it asks you to update PenLab.

!!! info "What Get plugins sends"
    Opening the page makes one anonymous request to GitHub for the list, plus one for each plugin icon or screenshot shown (also from the plugins collection's GitHub releases); installing downloads the plugin file from GitHub. PenLab sends a generic app name ("PenLab-Android") and nothing about you, your notes or your device. Nothing is fetched until you open the page.

## Install a plugin from a file

If someone sends you a plugin as an `.apk` file:

<div class="pl-steps" markdown>

1. Open **Settings › Plugins** and tap **Install a plugin from a file**.
2. Pick the `.apk` from Downloads, Drive or another place.
3. Android's installer opens. Confirm. The first time, Android first asks you to allow **Install unknown apps** for PenLab. Switch it on and go back.
4. The plugin appears in the list. Trusted plugins are on already; others need their switch turned on (and the consent dialog).

</div>

Android asks before every install, and **Play Protect** may show its "App scan recommended" screen, as in [Install PenLab](install.md#play-protect-app-scan-recommended).

!!! warning "Only install plugins you trust"
    A plugin is a full app. Install files only from people and places you trust.

<p class="pl-note" markdown><strong>Or use Get plugins.</strong> In Settings › Plugins, PenLab can download and install a plugin from the PenLab collection for you (see [Get plugins](#get-plugins)).</p>

## Uninstall a plugin

1. In **Settings › Plugins**, tap **Details** on the plugin.
2. Tap **Uninstall Name**.
3. Android shows its own uninstall prompt. Confirm.

You can also uninstall it like any app from Android's settings. To keep a plugin installed but unused, just switch it off.

<div class="pl-dev" markdown>
<div markdown>
<p class="pl-dev-h">Build a plugin</p>
A plugin is an ordinary Android app. The repository includes `sample-plugin`, a small complete example, and the developer guide documents exactly how PenLab and a plugin work together.
</div>

[Plugin developer guide](../plugins/index.md){ .md-button .md-button--primary }
</div>
