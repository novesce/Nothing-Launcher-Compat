# Dot Lock

Dot Lock 1.4 adds two resizable Android widgets. It works independently of the
launcher port. The APK requires Android 17 (API 37) or later. To place widgets
on a lock screen, you also need a host that supports them, such as Samsung
Good Lock with LockStar. Android keeps control of the lock screen and unlocking.

- **Ndot 55** displays the local time in the phone’s 12-hour or 24-hour format.
  The widget host selects the digits each minute without a repeating app alarm.
- **Steps and controls** shows a walker progressing toward your daily step goal.
  The four circles open Do Not Disturb, mobile hotspot, Bluetooth and sound
  settings. Android resolves the installed system Settings screens. If a
  direct shortcut is unavailable, the widget opens the closest available
  settings page.
- **Open fitness app** uses Android’s fitness app category. If none is
  registered, the button opens Samsung Health when installed, then falls
  back to Health Connect or Settings. The button label follows its destination.
  Steps always come from Android Health Connect.

## Build offline

Use your own unmodified **Nothing Widgets 3.5.4** (`com.nothing.hearthstone`,
version code `3050400`). Supply either its base APK or an APKM containing
one top-level `base.apk`. No configuration splits are needed. The expected
base APK is 43,240,275 bytes with SHA-256
`1978f024845d39f9d0386a930129e719d30db0df8536e7aef3acbe1a1f6cfb98`.

With Python 3.9+ in the repository root, verify the input first. This command
needs no Android SDK and creates no signing key.

```bash
widgets=/path/to/nothing-widgets.apkm  # or /path/to/base.apk
python3 -B tools/dotlock.py --check "$widgets"
```

For the full build, use Linux with a JDK, GCC supporting `-std=gnu23`,
`pkg-config`, Cairo with FreeType development files (`cairo-ft`), Android SDK
Platform 35 and Build Tools 35.0.1. Point `ANDROID_HOME` at the SDK or set
`ANDROID_JAR` directly. See [signing setup](../BUILD.md#choose-a-signing-key)
to reuse an existing key. The first build creates a local key if none is configured.
The launcher APK, APKEditor, JADX and Android NDK are unnecessary.

```bash
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/build-tools/35.0.1:$PATH"
python3 -B tools/dotlock.py "$widgets"
```

The builder verifies the base APK before reading two resources in a private
temporary directory. [clock.c](clock.c) rasterizes `res/font/ndot.otf` into
a digit atlas and emits two Android drawing programs. [panel.c](panel.c)
reads the dots from `res/drawable/ic_human_walking_1.xml` through `aapt2`
and generates 17 progress levels and a waiting state. The build checks
every minute in both clock formats, the accessible time, digit spacing and
all 18 walking frames before signing.

The output is `build/out/Dot-Lock.apk`. It contains generated graphics.
The original font file and Nothing’s application code stay out of the APK.
Keep the input and output private. The [toolkit license](../LICENSE) applies
to the original source code. Third-party resources remain separate.

## Install and place the widgets

To install or update `local.port.dotlock`, sign with the same key used for
any existing installation and run

```bash
adb install -r build/out/Dot-Lock.apk
```

1. Open your widget picker. On Samsung, use the lock screen editor in
   **Good Lock → LockStar** and select **App widgets**. Dot Lock has no
   app drawer shortcut.
2. Under **Dot Lock**, place **Ndot 55** above **Steps and controls**.
   Start at 4 × 1 and 4 × 2 cells respectively. Resize and save the layout.
3. Tap the center walking tile to open Dot Lock. Choose **Allow step access**
   to read today’s total from Health Connect. **Allow background refresh**
   is optional. The clock needs neither permission.
4. Use **Change step goal** to adjust the default 10,000 steps. The panel
   requests an update about every 30 minutes. Android controls the schedule.
   Tap the walker for a manual refresh.

The walker stays in its waiting state when the widget cannot read a total.
Check that a step source is writing to Health Connect and that Dot Lock has
the appropriate permissions. Dot Lock saves the goal locally and stores no
step history. It requests no Internet permission.
