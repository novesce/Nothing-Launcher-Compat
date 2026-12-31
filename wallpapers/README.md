# Dot Wallpapers

An optional static Android wallpaper picker for Android 12 and later. It reads four images from a user-supplied Nothing Wallpaper 1.9.9 APK at build time. It does not install or execute the vendor app. No wallpaper files are distributed here.

Use the SDK, Python and signing setup in [BUILD.md](../BUILD.md) with `aapt2` on PATH and Python FontTools 4.x for the generated title font. From the repository root run

```bash
python3 -B tools/wallpapers.py /path/to/wallpaper.apk
adb install -r build/out/Dot-Wallpapers.apk
```

The required input SHA-256 is `dd1af91af5dfdb465f883612ff97bf4a6b8ac8a307e2686faab2cbc0b277f928`. The builder checks the whole file and reads only the four named entries.

To use a downloaded picture, open **Dot Wallpapers → Choose from Downloads**. Select a file in Android’s file picker. You can also share a picture from My Files or Gallery to Dot Wallpapers. The preview shows a centered crop for your screen. Swipe or use the arrows to switch between the four included designs and your selected picture. Tap **Set wallpaper** and choose **Home screen**, **Lock screen** or **Both screens**.

With the updated launcher and Dot Wallpapers 1.1 installed, long-press an empty area on Home and open **Customization → Wallpaper & style**. Choose **Choose from Downloads**, **Dot Wallpapers** or **System wallpaper settings**. Without the companion the launcher keeps the original system route.

The picker uses a temporary grant for the chosen file and does not request photo library access. Its only manifest permission is for setting wallpaper. Android may restrict changes on managed devices.
