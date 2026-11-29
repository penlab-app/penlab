# PenLab

[![CI](https://github.com/penlab-app/penlab/actions/workflows/ci.yml/badge.svg)](https://github.com/penlab-app/penlab/actions/workflows/ci.yml)
[![Docs](https://github.com/penlab-app/penlab/actions/workflows/docs.yml/badge.svg)](https://github.com/penlab-app/penlab/actions/workflows/docs.yml)
[![Release](https://img.shields.io/github/v/release/penlab-app/penlab)](https://github.com/penlab-app/penlab/releases/latest)
[![Licence: GPL v3](https://img.shields.io/badge/licence-GPL--3.0-blue.svg)](LICENSE)

A fast, simple handwriting notebook for Android tablets. It is built around one idea: the pen
should feel instant, and everything else should stay out of its way.

- **Pen and eraser:** pressure-sensitive pens, a highlighter, a whole-stroke eraser and an area
  eraser. Fingers only pan and zoom; two- and three-finger taps undo and redo.
- **Pages:** A4 notebooks (true size) or endless canvases, with blank, lined, dotted, grid,
  engineering, graph, Cornell, isometric and problem-sheet paper. Page grid with bookmarks,
  insert and delete.
- **PDF:** import a PDF and write on it; export any notebook as a PDF with vector ink.
- **Handwriting search:** on-device recognition (ML Kit Digital Ink), no account and no network
  use after the one-time model download.
- **Layers, shapes and lasso:** togglable layers, hold-to-snap shapes, fill, rulers, and a lasso
  that selects, moves, resizes, rotates, copies and deletes.
- **Photos and text boxes** placed on the page, a dark page that stays ink-on-white in exports,
  and a library with folders and a trash.

## Install

Download the APK from the [latest release](https://github.com/penlab-app/penlab/releases/latest), or add
`https://github.com/penlab-app/penlab` in [Obtainium](https://obtainium.imranr.dev/) to get updates
automatically. PenLab also updates itself from **Settings › Updates**. Step by step:
[install guide](https://penlab-app.github.io/penlab/guide/install/).

## Documentation

Everything is at **https://penlab-app.github.io/penlab/**: the user guide, the codebase reference and
the plugin developer guide.

## Build

Requirements: JDK 17 or newer and the Android SDK with platform 36 (set `sdk.dir` in
`local.properties` or `ANDROID_HOME`). The Gradle wrapper is included.

```sh
./gradlew assembleRelease      # app/build/outputs/apk/release/
./gradlew testDebugUnitTest    # unit tests
./gradlew lintRelease          # Android lint
```

Without a keystore the release build is signed with your local debug key, so it installs but cannot
update an official release (Android requires the same key). Official releases are signed with the
project key; see [Build and release](https://penlab-app.github.io/penlab/develop/building/).

## Plugins

PenLab is the open-source base. Extra features (actions, screens, importers, exporters) come from
plugins: separate apps PenLab finds by itself and talks to through a small, versioned API. Start
with the [plugin developer guide](https://penlab-app.github.io/penlab/plugins/) and `sample-plugin/`.

## Design

UI rules and the reasons behind them are in [DESIGN.md](DESIGN.md).

## Contributing

Bug reports, fixes, docs and plugins are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) for how to build,
test and open a pull request, and the [Code of Conduct](CODE_OF_CONDUCT.md). Changes are listed in the
[changelog](CHANGELOG.md).

## Security

Please report vulnerabilities privately through GitHub's **Report a vulnerability** button on the Security
tab. Details in [SECURITY.md](SECURITY.md).

## Licence

PenLab is free software under the [GNU General Public License v3.0](LICENSE). Third-party
notices (fonts) are in [licenses/](licenses/).
