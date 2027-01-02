# Nothing Launcher Compat

An independent toolkit for running Nothing Launcher 5.0.11 on non-Nothing Android phones. Supply the matching APKM, build locally and sign with your own key. The repository contains the compatibility tools and original companion source. It includes no Nothing APKs, extracted artwork, personal icon packs or signing credentials.

**Status**  Android 15 and 17 have passed the core launcher tests below. This is an experimental port of one specific build. Android 14 and earlier are unsupported.

## Get started

Read [Build locally](BUILD.md) for the exact input hashes, required tools and signing setup. With the environment ready, run

```bash
./build.sh --check /path/to/launcher.apkm
./build.sh --firefox /path/to/launcher.apkm
adb install -r build/out/port-firefox.apk
```

Open Nothing Launcher from your app drawer before choosing it as Home in Android's default app settings. Keep your previous launcher available. To switch back, use the same settings page.

- **Stock search** — omit `--firefox` to keep the original dock provider.
- **Firefox search** — `--firefox` selects the full Firefox search widget when available, with compact and legacy providers as alternatives. It checks release, beta and Nightly in that order for the current profile. The usual dock returns if Firefox is unavailable. Android must allow widget binding. Your default browser and app drawer search stay unchanged.
- **Portable preview** — add `--portable` for a build without ARM64 libraries. Some features that require native code may be absent or fail. Prefer the ARM64 build on compatible phones.
- **Icons** — long-press an empty area and open Customization → Icon Pack to choose monochrome or original icons. The selection is local to the launcher.

## Dynamic Color

Long-press an empty area on Home and open **Customization → Dynamic Color**. Choose **Standard** or **Extra Dark** and tap **Apply**. Both follow Android's light and dark modes. Extra Dark uses deeper neutral surfaces in dark mode, including a black settings background. It leaves the light palette unchanged.

The port uses the 22 light and dark color roles from Nothing Dynamic Color 1.0 and the night tones from the Android 17 Extra Dark overlays. These are local to the launcher and [Dot Widgets](widgets/README.md). Android supplies the neutral tones, which can vary by device. No system overlays, elevated permissions or extra Nothing packages are required. This does not change the system theme or generate a new palette from your wallpaper.

Apply also sends the selection to the updated Dot Widgets on the same profile. If you add or reinstall Dot Widgets later, tap **Apply** again to sync it.

## Installation notes

The package name is still `com.nothing.launcher`. Android requires the same signer for in-place updates. An official installation and this build cannot coexist under that name. Do not remove your system launcher. Back up your private signing key and password separately from the source repository.

## How it works

The builder verifies the bundle and splits before processing them. It merges them locally, checks each targeted edit against the expected classes and reassembles only the affected DEX partitions. It supplies Android widget hosting, display metrics, gesture fallbacks and launcher-local theme preferences in place of system-only integrations.

App taps use two critically damped, zero-velocity springs with stiffness 300 for position and 363 for growth. A GNU23 generator samples both at 1 ms intervals. The launcher draws the icon in its own view hierarchy, requests a scale-up from its bounds and starts the app without waiting for the animation. Android owns the new window. The icon fade is tuned for that handoff and can look different across devices. Turning off system animator duration skips the local effect.

When you swipe Home, the port gives Android the destination bounds of the app icon. The icon stays in its original cell even if the system interrupts the gesture or skips the completion callback. If the target is missing or has no layout yet, Android can use its default destination.

Recents, system-wide navigation, proprietary cards, predictions, desktop integration and double-tap screen lock depend on OS services. Some vendor options can still appear even when the service is missing. No root, privileged installation or separate compositor is required. The original application remains third-party software running on your phone. Review its permissions before use.

## Optional companions

- [Dot Widgets](widgets/README.md) builds 21 Android widgets from source, including clocks, weather, photos, battery and media. It generates its own artwork and dot font. Weather starts without a city.
- [Dot Lock](dotlock/README.md) builds a dotted clock and a step panel with four settings shortcuts for Android 17+. The offline builder extracts the Ndot 55 font and walking artwork from your own Nothing Widgets 3.5.4 APK or APKM.
- [Dot Wallpapers](wallpapers/README.md) builds an offline picker with an optional phone catalog, 20 colors, a local generative studio, Atmosphere, Glass, Depth and live motion. It supports Downloads, shared images and separate Home and Lock choices.

## Verification

Run `./tests/check.sh` with GCC, a JDK and Python. The host tests cover spring interpolation and screen geometry at 30–144 Hz. They also verify that the launcher and Dot Lock builders reject invalid packages. No Android input is required for these tests.

For the interrupted Home gesture check, use a disposable emulator with the port running and a YouTube shortcut visible on the current page. With the build tools on PATH and `ANDROID_JAR` set, run `./tests/return-home.sh emulator-5554 com.google.android.youtube` using your emulator serial. The temporary test activity simulates a system that never confirms the return animation. The test checks that the launcher reports a destination without handing off a separate icon surface.

For the Home rebuild check, use an unlocked disposable emulator with the port selected as Home, two or more populated pages and a Dot Widget. Run `./tests/home-recreate.py emulator-5554`. It switches the emulator’s Noto Serif/Source font overlay in both directions while Home is asleep, then repeats with activity recreation. It compares the saved positions and measured views after each change and restores the original overlay state on exit.

To check for disappearing widgets after an update, open Home on the same disposable emulator. Run `./tests/widget-resume.sh emulator-5554 /path/to/Dot-Widgets.apk` with Android Build Tools on PATH. The test updates Dot Widgets in place while the display is off, wakes the emulator and checks that each widget still has measured content and the same binding. Use an APK signed with the installed widget app’s key.

| Environment | Checks performed |
| --- | --- |
| Android 15 emulator, ARM64 translation | Drawer search, Back key and both edge gestures, widget picker, clock placement, cold restart with the clock saved and app launches |
| Android 17 emulator, ARM64 translation | Home, drawer, app open, quick return, animation-disabled launch and widget discovery |
| Android 17 Samsung, ARM64 | In-place update, default Home association, existing widget and shortcut positions, Firefox Nightly dock binding |
| x86_64 portable preview | Startup and drawer smoke tests on Android 15 and 17 |

The phone's default launcher may hide its own redundant shortcut when rebuilding the workspace. App launches and widget interactions vary by manufacturer. Android 16 has not been tested.

## License

The original code in this repository is available under [GPL-3.0-only](LICENSE). Nothing's software, marks and artwork remain separate. Supply your own files and keep the resulting patched APK private. This project is independent of Nothing and Mozilla.
