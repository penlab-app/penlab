# Changelog

All notable changes to PenLab are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/) (0.x means the app and its plugin API are still changing).

## [Unreleased]

Work in progress, not released yet.

### Added

- Pen options as spinning rings round the corner wheel (size, colour, pen, line), in place of the options panel in the wheel shape.
- Library sidebar and a list view for the library, next to the cover grid.
- Plugins can contribute their own stroke family and layer (in progress).
- A clear message when two plugins try to use the same plugin id.
- A daily check for a new PenLab release (in progress).
- Open-source project files: CI, contributing guide, code of conduct, security policy, issue and
  pull request templates.

### Changed

- Notebook covers on the canvas are cropped to fill the cover (in progress).
- General cleanup of the code base.

## [0.1.1] - 2026-11-28

### Changed

- Library menus (notebook, folder and Import) use the same icon style as the notebook menus.
- First update published after 0.1.0, to test updating through the app and Obtainium.

## [0.1.0] - 2026-11-28

First public test release.

### Added

- Notebooks with A4 pages, endless canvases, and PDFs you can write on and export.
- Pen-only ink with palm rejection; two-finger tap to undo, three-finger tap to redo.
- Lasso select, move, resize, copy and paste, with edge scrolling.
- Folders, library sort (Recent, Name, Kind) and a trash with restore.
- Present mode and projector view for class.
- Bug / idea form that sends a report through the share sheet.
- Updates from inside the app (Settings › Updates) and plugins installed from a file.

[Unreleased]: https://github.com/penlab-app/penlab/compare/v0.1.1...HEAD
[0.1.1]: https://github.com/penlab-app/penlab/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/penlab-app/penlab/releases/tag/v0.1.0
