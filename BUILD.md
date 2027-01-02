# Build Nothing Launcher Compat locally

Use your own unmodified Nothing Launcher **5.0.11 (50011514)** APKM for
`com.nothing.launcher`, ARM64, xxhdpi, English and French. Both build modes
take the same bundle. Keep it and all third-party tools outside this checkout.
The build runs offline and has no installation step.

## Check the input

From the project root, with Bash and Python 3.9 or newer, run

```bash
bundle="$HOME/Downloads/launcher.apkm"  # substitute your file
./build.sh --check "$bundle"
```

This checks the exact APKM and all five APKs in memory. It creates no build
directory or signing key. A different release, split set or repackaged archive
will fail before APKEditor runs.

| Input | Required SHA-256 |
| --- | --- |
| APKM (35,766,860 bytes) | `cb9e5238b145762819fde58cabfb8a4c85f9b5df2c1703c4eb1ebc7c73693cc0` |
| `base.apk` | `de8e352d85f8df3bd70008f3be7b3cb4cbc833ac0da406d627988d719e92b89d` |
| `split_config.arm64_v8a.apk` | `383145e95c727193530024d11a4cb7d76538ab57df08a344eada600f31decc5b` |
| `split_config.en.apk` | `4eb494b79a89502ad3390045b1219ba4ab8bcc22290e9a44f5934ece91c4f7cc` |
| `split_config.fr.apk` | `a46eaad862cc1b597c0c472f31aaefe6f7ae4f3fc9a5e85f2ecb47045f7f0fa1` |
| `split_config.xxhdpi.apk` | `303daa090bb6b5db6e6217157a7bd0cae7ef4e41b12406dee2180e09d93f92a7` |

## Supply the tools

Use a case-sensitive Linux filesystem with space for at least 2 GiB of
intermediates and enough memory for a Java heap of up to 4 GiB. The work
directory must allow execution of the small GNU23 motion generator.

* Install a full JDK with `java`, `javac` and `keytool`, GCC with
  `-std=gnu23` support, and ripgrep (`rg`). The reference build used
  OpenJDK 27.0.1.1, GCC 16.2.1, ripgrep 16.0.0, Bash 5.3 and Python 3.14.
* Install Android SDK Platform 35 and Build Tools 35.0.1 through the SDK
  Manager. Put that Build Tools directory on `PATH` for `aapt2`, `d8`, `zipalign`
  and `apksigner`. Use trusted, absolute tool paths.
* Obtain the standalone APKEditor 1.4.9 JAR from REAndroid/APKEditor
  and the JADX 1.5.6 distribution from skylot/jadx. Use the latter's
  `lib/jadx-1.5.6-all.jar` for its smali libraries. The builder checks
  both JARs against these hashes before loading them.

| Required tool | SHA-256 |
| --- | --- |
| APKEditor 1.4.9 (ARSCLib 1.3.9) | `a9cd40df818845456be6d696de6110c89edf4b0a0580cb83438ed6b25a366e67` |
| JADX 1.5.6 all JAR | `64d790f74a8528b38f622942fabeebb97fe4925057229260907b2f8abc3d7a24` |

Adjust these example paths to your local installation.

```bash
export APKEDITOR_JAR="$HOME/tools/APKEditor-1.4.9.jar"
export JADX_JAR="$HOME/tools/jadx-1.5.6/lib/jadx-1.5.6-all.jar"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$ANDROID_HOME/build-tools/35.0.1:$PATH"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"

sha256sum "$APKEDITOR_JAR" "$JADX_JAR" "$ANDROID_JAR"
command -v java javac keytool gcc rg aapt2 d8 zipalign apksigner
```

`ANDROID_JAR` accepts the absolute path to a compatible SDK platform JAR.
If unset, it defaults to the Platform 35 path above under `ANDROID_HOME`.
SDK packages may vary by revision. The following fingerprints identify
the reference Linux SDK files and are for comparison only.

| SDK file | Reference SHA-256 |
| --- | --- |
| Platform 35 `android.jar` | `4566663c3876e022b4fa4ced8c8697c4ab1688267f090114fd92d027b32e619b` |
| Build Tools `zipalign` | `a205d94a45c8522ca1b571dcbe190df145c818f0a29dfb366e4dd78eef4f56a7` |
| `lib/d8.jar` (8.6.2-dev) | `305622ad00535684534eb8f742cbf5e628a9abc09d8ea4d39d1babb95bf0cee5` |
| `lib/apksigner.jar` (0.9) | `00ef9948f843fe395d2440ae3ef41405b8040a6d5d46493bd1902ac0ee6deae7` |

## Choose a signing key

The first build creates `$HOME/.nothing-launcher-compat/` with mode 0700,
a local RSA-3072 key in `signing.p12` and a random password in `keypass`.
Both files have mode 0600. Back up both privately to keep signing updates
with the same identity. Both modes reuse this key. If a file is missing from
an existing key directory, restore it from backup.

To use an existing PKCS#12 key instead, set both paths **before building**.
The key and store must share a password. Put that password on the first line
of the password file. Supply `KEY_ALIAS` if the store has multiple entries.

```bash
export KEYSTORE="$HOME/private/launcher.p12"
export KEY_PASS_FILE="$HOME/private/launcher.pass"
export KEY_ALIAS=compat  # replace with your alias, or omit for a single key
```

Keep signing files outside the checkout in a directory only you can write.
Use regular files owned by you with mode 0600. The builder rejects symbolic
links and files with multiple hard links. Never put passwords on the command
line or commit credentials.

## Build and verify

```bash
./build.sh "$bundle"              # ARM64, build/out/port.apk
./build.sh --portable "$bundle"   # optional preview, build/out/port-portable.apk
./build.sh --firefox "$bundle"    # Firefox dock, build/out/port-firefox.apk
```

The Firefox switch can be combined with the portable preview to produce
`build/out/port-portable-firefox.apk`. It leaves Android browser defaults alone.

The default build retains all five native ARM64 libraries. The portable
preview omits native libraries and skips Rive initialization for x86_64
and other hosts. **Rive-based screens may be missing or incomplete.**

Each run uses a fresh private directory under ignored `build/`. For a
read-only source tree, create `build/` with mode 0700 before making the
sources read-only. The builder merges only verified splits, disassembles
five DEX files, replaces the edited classes in their original DEX files,
then adds motion and color controls as `classes6.dex`. The builder uses
`aapt2` to match the two local color tables to the merged launcher's resource
IDs and checks both tables before packaging. It verifies the repacked DEX,
color tables and library contents, fixes ZIP entry order and timestamps, aligns for 16 KiB
native library pages, signs and verifies. Only a verified APK replaces
the previous output. Temporary files are removed on normal exit or error.

To repeat the final checks independently, run

```bash
apk=build/out/port.apk
zipalign -c -P 16 4 "$apk"
apksigner verify --verbose "$apk"
sha256sum "$apk"
```

For a reproducibility check, compare the printed SHA-256 values from two
clean runs with the same sources, tool versions, mode and RSA key. A new
signing identity changes the signed APK. Keep the generated APKs and any
intermediate files private.
