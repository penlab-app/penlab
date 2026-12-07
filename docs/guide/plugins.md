# Plugins

Plugins add extra features to PenLab. They are separate apps, and you decide which ones are on.
{ .pl-lede }

PenLab on its own is complete: pen, pages, PDF, search and export all work with no plugins. A plugin can add things such as an extra button, a new screen, or the ability to import another file format.

<figure class="pl-panel" markdown>
![Settings, Plugins: Sample plugin, adds Word count and Hello screen, marked Trusted, with a switch, Details and an Uninstall button](../assets/settings-plugin.webp)
<figcaption>Settings › Plugins in PenLab: one plugin, trusted, switched on.</figcaption>
</figure>

## What a plugin is

A plugin is a small Android app of its own. It does not change PenLab. When you install one, PenLab finds it by itself and lists it in **Settings › Plugins**. If you uninstall the plugin app, its entries disappear. Anything a plugin already put on your page, such as text or a picture, stays as ordinary page content.

If a plugin crashes or takes too long, PenLab switches it off for that session and shows one message. PenLab itself keeps running.

## Settings › Plugins

Open **Settings** and scroll to **Plugins**. If there are none, it says "No plugins installed. A plugin is a separate app; PenLab finds it by itself and lists it here."

Each plugin has a row with:

- Its **name** and a short line saying what it adds (for example "Adds Word count, Hello screen") and whether it is trusted.
- A **switch** to turn it on or off.
- **Details**, which opens the technical lines: its package name, what it adds, which permissions it says it uses (shown so you can judge it; PenLab does not grant anything extra), and whether it is signed with PenLab's certificate. **Uninstall** is here too.

### Trusted and Not verified

<div class="pl-two" markdown>
<div class="pl-card" markdown>
<p class="pl-card-h">Trusted</p>
Signed with the same certificate as PenLab, so it comes from the PenLab team.

<div class="pl-sw pl-on"><i aria-hidden="true"></i>On by itself</div>
</div>
<div class="pl-card" markdown>
<p class="pl-card-h">Not verified</p>
<p class="pl-card-sub">The label reads "Not verified: from another developer".</p>

Signed by someone else. PenLab cannot vouch for it.

<div class="pl-sw"><i aria-hidden="true"></i>Off until you switch it on</div>
</div>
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

<p class="pl-planned" markdown><strong>In-app catalog: planned.</strong> Today you install from a file.</p>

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
