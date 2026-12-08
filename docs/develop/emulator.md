# Tablet emulator on the laptop

A Galaxy Tab S9–sized Android emulator, for screenshots and UI checks without touching the real tablet. It runs
headless (no window) on the laptop; you see it through `adb` screenshots. Set up on 8 Dec 2026.

| What | Value |
|---|---|
| AVD name | `penlab-tab` |
| System image | `system-images;android-36;google_apis;x86_64` (Android 16, Google APIs, no Play Store) |
| Screen | 2560 x 1600, density 274 (landscape, like the Tab S9); 3 GB memory, 4 cores |
| Where it lives | `~/.android/avd/penlab-tab.avd/` and `~/.android/avd/penlab-tab.ini` (the device), `~/Android/Sdk/emulator/` and `~/Android/Sdk/system-images/android-36/` (the programs) |

The tablet in the emulator is a fresh device: it has none of the owner's notebooks or plugins, so anything can be
installed or cleared there.

## Which adb

On this laptop `adb` (in `~/.local/bin`) is the Windows adb, which talks to the real tablet. The emulator runs inside
WSL, so talk to it with the Linux adb from the SDK on its own server port, which keeps the two apart:

```sh
export ANDROID_ADB_SERVER_PORT=5038
alias eadb='~/Android/Sdk/platform-tools/adb -s emulator-5554'
```

Every command below uses `eadb`. It can never reach the real tablet.

## Start it

```sh
~/Android/Sdk/emulator/emulator -avd penlab-tab -no-window -gpu swiftshader_indirect -no-snapshot-save -no-audio -no-boot-anim -cores 4 &
eadb wait-for-device
eadb shell getprop sys.boot_completed   # prints 1 once Android has started (about three minutes)
```

- `-no-window`: no window on the laptop (it runs under WSL2, which has no display for it).
- `-gpu swiftshader_indirect`: draws with the processor instead of a graphics card. Slower, but works everywhere.
- `-no-snapshot-save`: each start is a cold boot; nothing from the last session is kept in memory.
- Run one emulator at a time. Two at once (8 Dec) starved each other and both crashed ("detected a hanging thread").
- Just after booting, "System UI isn't responding" can appear once: tap Wait.

## Use it

```sh
eadb install -r app/build/outputs/apk/debug/app-debug.apk   # a debug build
eadb exec-out screencap -p > shot.png                       # a screenshot
eadb shell cmd uimode night yes                             # dark mode (no = light)
eadb shell wm size 1200x1600                                # a narrower screen; `wm size reset` undoes it
eadb reverse tcp:8790 tcp:8790                              # the emulator's localhost:8790 is the laptop's
```

## Stop it

```sh
eadb emu kill
```

If that does not answer: `pkill -f "emulator.*penlab-tab"`.

## Delete it

Stop it first, then remove the device and, if nothing else needs them, the programs:

```sh
~/Android/Sdk/cmdline-tools/latest/bin/avdmanager delete avd -n penlab-tab    # removes ~/.android/avd/penlab-tab.*
~/Android/Sdk/cmdline-tools/latest/bin/sdkmanager --uninstall "system-images;android-36;google_apis;x86_64" emulator
```

Or by hand: delete `~/.android/avd/penlab-tab.avd`, `~/.android/avd/penlab-tab.ini`,
`~/Android/Sdk/system-images/android-36` and `~/Android/Sdk/emulator`. Together they take about 6 GB.
