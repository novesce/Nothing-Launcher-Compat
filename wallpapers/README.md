# Dot Wallpapers 2.0

An offline Android 12+ wallpaper picker and live wallpaper service. Open **Dot Wallpapers** or use the port’s **Customization → Wallpaper & style → Dot Wallpapers** shortcut. Use **All wallpapers** to filter by phone or select **Solid colors**.

## Using the picker

- Tap a tile to preview it. Swipe or use the arrows to move through the collection. **Downloads** opens the system file picker. Sharing an image to Dot Wallpapers also works.
- **Wallpaper Studio** combines Terrain, Orbit, Waves or Geometry with six palettes. **Generate** creates another variation. The first three subjects use a small neural decoder trained locally at build time on synthetic contours. Geometry uses an original geometric pattern generator. These are abstract designs. Nothing’s hosted image generator and free-form text prompts are unavailable.
- **Atmosphere** softens the image. **Glass** adds fluted refraction. **Depth** keeps the area you tap sharp. Adjust the strength with the slider. These are local effects. Depth uses a focus mask and a displacement mesh and cannot overlap Samsung’s lock-screen clock.
- Choose **Set wallpaper → Home screen**, **Lock screen** or **Both screens**. Android decides final cropping and whether separate destinations are supported. Unmodified stock images are passed through at their original resolution.
- **Live wallpaper…** opens Android’s confirmation screen for Dot Motion. The image drifts briefly, settles and responds to touch and launcher offsets. Live Atmosphere fades from sharp to soft on unlock. Motion stops when hidden. Solid colors are static. The same service shares a design if applied to both screens.

The APK does not request Internet or photo-library access. It reads the file selected in Android’s picker using a temporary grant. A live preview and the current live design use private app storage. The current design can stay there after switching to another wallpaper. Installing an update does not set a wallpaper.

## Sources and coverage

The base build reads four images (Azuron, Embrin, Emyl Dark and Emyl Light) and 20 color values from a local **Nothing Wallpaper 1.9.9** APK with SHA-256 `dd1af91af5dfdb465f883612ff97bf4a6b8ac8a307e2686faab2cbc0b277f928`.

The optional expanded build includes 59 additional distinct images, for 83 choices in all. The [Nothing Archive device index](https://github.com/spike0en/nothing_archive/blob/main/website/docs/official.md) points to [the files hosted on Internet Archive](https://archive.org/download/nothing-archive/spike0en/walls/). This is a community archive. The inventory covers the sets below. Other firmware, regional or online variants may exist.

| Collection | Images |
| --- | ---: |
| Phone (1) and Phone (2) shared set | 4 |
| Phone (2) additional | 4 |
| Phone (2a) and (2a) Plus | 7 |
| Phone (2a) Plus Community Edition | 6 |
| Phone (3a) and (3a) Pro | 8 |
| Phone (3a) Community Edition | 4 |
| Phone (3a) Lite | 4 |
| Phone (3) | 4 |
| Phone (4a) | 4 |
| Phone (4a) Pro | 3 |
| Phone (4b) | 3 |
| CMF Phone 1 and CMF Phone 2 Pro | 4 each |

The [catalog](stock.tsv) stores the SHA-256, relative archive path and collection label for each image. Phone (2) repeats the four Phone (1) files byte for byte, so both filters use one copy. The repository includes no wallpaper artwork. The source license covers the toolkit code. Use third-party files only as permitted by their owners.

## Build locally

Use the Linux SDK and signing setup in [BUILD.md](../BUILD.md), with Android Build Tools 35.0.1 on PATH. Install NumPy and FontTools for Python. The native code requires the Android NDK r29 Linux sysroot and linker, GNU23 GCC (tested with GCC 16), `aarch64-linux-gnu-gcc` and `arm-none-eabi-gcc` on PATH. The host GCC must support -m32 and -m64. The native script targets Android API 31 and links all four ABIs with 16 KiB page alignment. The trainer runs on the build host, and the app only runs the decoder.

From the repository root, choose one build command. Reuse your original signing key to update an existing installation.

```bash
export ANDROID_NDK_ROOT=/path/to/android-ndk-r29
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
apk=/path/to/wallpaper.apk
stock="$HOME/.cache/dot-wallpapers"

# Base catalog, entirely offline
python3 -B tools/wallpapers.py "$apk"

# Expanded catalog, explicitly fetch missing images via curl (about 150 MiB)
python3 -B tools/wallpapers.py "$apk" --fetch-stock "$stock"

# Expanded catalog, offline from previously downloaded files
python3 -B tools/wallpapers.py "$apk" --stock-dir "$stock"

adb install -r build/out/Dot-Wallpapers.apk
```

## Checks

Run the following from the repository root. The APK audit needs Pillow. The native test runs on Linux with GCC sanitizer support.

```bash
python3 tests/wallpapers.py build/out/Dot-Wallpapers.apk
mkdir -p build/test
OPENBLAS_NUM_THREADS=1 python3 -B tools/wallpaper_model.py > build/test/model.h
gcc -std=gnu23 -O2 -Wall -Wextra -Werror -Ibuild/test \
    -fsanitize=address,undefined,float-cast-overflow -fno-sanitize-recover=all \
    tests/wallpapers.c -lm -o build/test/studio
build/test/studio
```
