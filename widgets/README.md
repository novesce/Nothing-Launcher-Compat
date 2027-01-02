# Dot Widgets

Dot Widgets is an optional Android companion under GPL-3.0-only. It provides
21 home screen widgets through standard Android `RemoteViews`. It builds
independently of the launcher and runs on Android 12 (API 31) or newer.
Look for **Dot Widgets** in the launcher's widget picker. There is no app
drawer entry.

The build takes **no APK or APKM input**. The GNU23 program in `src/art.c`
draws the clock hands, compass, weather symbols and other vector artwork.
`src/dots.py` turns original dot patterns into a small display font with
FontTools. `src/make.py` generates Android layouts, provider descriptors,
time zone choices and the manifest. All generated resources stay in the
local build directory. The build does not download or upload anything.

## Dynamic Color

**Standard** follows the system's light and dark modes. **Extra Dark** uses
black card backgrounds and darker panels when Android is in dark mode.
Choose the palette for all widgets from the host's widget configuration
action where available, or from **Customization → Dynamic Color** in the
updated launcher. Configuration is optional when adding a widget. Changing
the palette keeps the same widget IDs and reuses cached weather data.

The generator in [tools/colors.py](../tools/colors.py) creates day and night
resources and matching RemoteViews layouts for both choices. Keep that file
with the widget sources when building separately. The launcher and widgets
can run independently. A change in the widget settings affects widgets only.

## Build locally

Use Linux with Bash, coreutils, a writable and executable `/tmp`, and these tools
already installed.

- GCC with `-std=gnu23` and C23 `constexpr` support. Set `CC` to select another
  compatible compiler.
- Python 3.10 or newer with FontTools 4.x available to `python3`.
- A JDK with `javac --release 11` support and `keytool` for development signing.
- Android SDK Platform 35 and Build Tools 35.0.1, including `aapt2`, `d8`,
  `zipalign` and `apksigner`.

Set `ANDROID_HOME` to your SDK root. The script looks for
`platforms/android-35/android.jar` and `build-tools/35.0.1` there. With a
different SDK layout, set `ANDROID_JAR` to the platform JAR and
`ANDROID_BUILD_TOOLS` to the tools directory, or put the tools on `PATH`.

From the repository root, run the following for an aligned **unsigned** APK.

```bash
bash widgets/build.sh
```

For a **development-signed** APK, run

```bash
bash widgets/build.sh --dev
```

Each invocation prints the APK path and creates a fresh private directory
under `/tmp`. The script checks alignment, removes intermediates on exit
and leaves only the requested APK after success. Remove the output directory
after testing. Keep builds and keys outside the source tree.

### Signing and updates

The default build needs a signature before installation. The `--dev` option
generates a one-time key and random password, signs the APK, verifies the
signature and deletes the temporary credentials on exit. Each run has a new
signing identity. Android will reject an in-place update signed with a different
key. Removing the installed app also removes its widget settings.

For repeatable local updates, sign the unsigned output with the same private
development keystore each time. Set `DEV_KEYSTORE` to an existing keystore
outside the checkout and put `apksigner` on `PATH`. Let the tool prompt for
the password.

```bash
unsigned=$(bash widgets/build.sh --unsigned)
signed="$(dirname "$unsigned")/Dot-Widgets-local.apk"
apksigner sign --ks "$DEV_KEYSTORE" --out "$signed" "$unsigned"
apksigner verify --verbose "$signed"
```

## Use and limitations

- **Clocks and dates** follow the host's time format and update through
  Android’s standard `TextClock` and `AnalogClock` views. Android fits each
  row to the space the host actually gives it, including during resizing.
  The red dot on both analog faces is the system clock’s seconds hand.
  Android controls its refresh rate. No app timers or wakeup alarms are used.
  Calendar labels and the World Clock city have separate rows. Time
  updates and text fitting work without a vendor service or a specific
  launcher font. World clock starts at UTC. Tap it to choose from the
  included time zones. Tap Countdown to set a date. Alarm and calendar
  shortcuts depend on available handlers.
- **Weather** starts with **Set city**. There is no default city, device
  location lookup or automatic request before setup. Search sends the entered
  name to Open-Meteo. Selecting a result enables forecasts for that city's
  coordinates. All strips share one choice and show Celsius. Tap the city to
  refresh, change it or clear the choice and cached weather. Removing the
  last strip also clears them. A tap elsewhere on the strip opens the
  weather app registered with Android. If none is registered, it tries
  Nothing Weather and then the widget’s city settings.
- **Battery and weather** request updates every 30 and 60 minutes respectively.
  Android may delay updates. Tap Battery for a fresh reading. Weather can
  show cached readings during outages. Weather data comes from
  [Open-Meteo](https://open-meteo.com/) ([CC BY 4.0](https://creativecommons.org/licenses/by/4.0/))
  and city results use [GeoNames](https://www.geonames.org/).
- **Photo and Panorama** open the Android document picker, with the system
  photo and content pickers as fallbacks. Each widget keeps a thumbnail in
  app-private storage until replaced or the widget is removed.
- **Compass and breathing** open interactive screens. Compass tries Android’s
  rotation vector, then the geomagnetic rotation vector, then an accelerometer
  and magnetometer together. The Home screen shows a static preview. Sensor
  listening and breathing animations stop when the screen is paused.
- **Media** sends playback buttons to Android's active player. Playback
  behavior depends on that player. The widget does not read notifications
  or display album art.

The only requested permission is Internet access for weather. The app does
not enumerate installed apps. It checks specific shortcut targets. Widget size,
previews, text fitting and color changes depend on the host. Android supplies
fallback glyphs for scripts outside the dot font. The artwork and layout are
independent designs and do not require vendor services.
