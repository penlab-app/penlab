# Contributing to PenLab

Thanks for wanting to help. PenLab is free software (GPL-3.0) and every kind of contribution is welcome:
bug reports, fixes, documentation, and plugins. This page is the short version; the full guides are on
the documentation site.

- Build and test: <https://penlab-app.github.io/penlab/develop/building/>
- Contributing guide (workflow, code style, recipes): <https://penlab-app.github.io/penlab/develop/contributing/>

By contributing you agree that your work is released under the project's [GPL-3.0 licence](LICENSE).
Please follow the [Code of Conduct](CODE_OF_CONDUCT.md).

## Build and test

You need JDK 17 or newer and the Android SDK with platform 36 (`sdk.dir` in `local.properties`, or
`ANDROID_HOME`). The Gradle wrapper is included.

```sh
./gradlew :app:testDebugUnitTest        # unit tests
./gradlew :plugin-sdk:testDebugUnitTest # plugin SDK tests
./gradlew :app:lintRelease              # Android lint
./gradlew :app:assembleDebug            # build the app
```

CI runs these same tasks on every pull request. Unit tests do not cover drawing, gestures or Compose
layout, so for those changes try the app on a tablet and say what you tried in the pull request.

## Branches and pull requests

1. Start from `main`, the default branch, and make a branch with a short name (`feat/...`, `fix/...`, `docs/...`).
2. Keep one pull request about one thing. Say what changed, why, and how you checked it. The pull
   request template has a short checklist.
3. Open a pull request against `main`. CI must pass, and a maintainer reviews it before it is merged.
4. If you change something a user sees, a file format or a plugin API, update the matching page under `docs/`,
   and add a line to `CHANGELOG.md` under "Unreleased".

Never commit signing keys, passwords or personal data.

## Code style

- Kotlin official style, two-space indentation, trailing commas in multi-line parameter lists. Match the
  code around you; there is no formatter.
- Comments explain why (the reason for a rule, the bug it came from, where a number comes from), not what
  the code does.
- Small files, one concept per file, named after it. Pure logic is split out so unit tests can call it;
  composables stay thin.
- Add unit tests for logic. Tests mirror the source path.
- Small named constants with units in the name (`HOLD_MS`, `EDGE_ZONE_DP`), not magic numbers.
- UI uses the theme tokens (colours, spacing, text styles, shapes), not literal values. The pen path
  must never wait for disk, network or plugin work.
- No emoji in code, comments, UI text or docs.

## Commit messages

A short sentence that says what changed, usually starting with the area and a colon, and the reason when
it is not obvious. One logical change per commit, with its tests. Examples from the history:

```text
Library: Sort button (Recent, Name, Kind) beside the folder trail.
Trash manager: a double tap on Restore or Delete cannot run twice; clearer message when the folder is gone.
Test: a trashed notebook's deletion time survives LibraryMigration.
```

## Reporting bugs and ideas

- In the app: **Bug / idea**, write a few lines, then **Send**. It makes a report with your app version and
  device already filled in.
- Or open an issue on GitHub using the bug report or feature request form. Please do not attach notebooks
  with private notes.

## Plugins

Extra features (actions, screens, importers, exporters) live in plugins: separate apps that PenLab finds by
itself and talks to through a small, versioned API. They do not go into this repository. Start with the
[plugin developer guide](https://penlab-app.github.io/penlab/plugins/) and `sample-plugin/`.

## Security problems

Please do not open a public issue. See [SECURITY.md](SECURITY.md).
