# Security policy

## Supported versions

PenLab is in early development (0.x). Security fixes go into the latest 0.x release only. Please update
to the newest release (Settings › Updates, or the
[releases page](https://github.com/penlab-app/penlab/releases/latest)) before reporting.

## Reporting a vulnerability

Please report security problems privately, not in a public issue.

Use GitHub's private reporting: open the **Security** tab of this repository and choose
**Report a vulnerability**
([direct link](https://github.com/penlab-app/penlab/security/advisories/new)).

Helpful things to include:

- What the problem is and what an attacker could do with it.
- The PenLab version (Settings › Updates) and the Android version and device.
- Steps to reproduce, or a small example file or app that shows it.
- Anything you already know about a fix.

## What to expect

PenLab is maintained by a small group of volunteers. We will read your report, tell you whether we can
reproduce it, and work on a fix as soon as we reasonably can. We cannot promise exact response times. We
are happy to credit you in the release notes if you want that.

Areas we especially care about: the plugin bridge (what a plugin app can do or read), the in-app update
check and installer hand-off, importing PDFs and other files, and anything that could expose or lose a
user's notes.
