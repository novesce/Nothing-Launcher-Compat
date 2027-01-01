#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Run in the private build directory. GCC emits code, the NDK supplies
# Bionic headers, ABI-specific startup objects and the Android linker.
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
src="$root/wallpapers"
tools="${ANDROID_NDK_ROOT:?Set ANDROID_NDK_ROOT to the NDK r29 directory}/toolchains/llvm/prebuilt/linux-x86_64"
sys="$tools/sysroot/usr"
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=1 python3 -B "$root/tools/wallpaper_model.py" >model.h
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
    runtime=()
    case $abi in
      arm64-v8a) target=aarch64-linux-android; cc=aarch64-linux-gnu-gcc
        arch=(-march=armv8-a -mno-outline-atomics -ffixed-x18) ;;
      armeabi-v7a) target=arm-linux-androideabi; cc=arm-none-eabi-gcc
        arch=(-march=armv7-a -mthumb -mabi=aapcs-linux -mfloat-abi=softfp -mfpu=neon -fno-short-enums)
        runtime=("$("$cc" "${arch[@]}" -print-libgcc-file-name)") ;;
      x86_64) target=x86_64-linux-android; cc=gcc
        arch=(-m64 -march=x86-64 -mstack-protector-guard=global) ;;
      x86) target=i686-linux-android; cc=gcc
        arch=(-m32 -march=i686 -msse2 -mfpmath=sse -mstackrealign -mlong-double-64 -mstack-protector-guard=global)
        runtime=("$tools"/lib/clang/*/lib/linux/libclang_rt.builtins-i686-android.a) ;;
    esac
    mkdir -p "lib/$abi"
    lib="$sys/lib/$target/31"
    "$cc" -std=gnu23 -O3 -fPIC -fvisibility=hidden -fstack-protector-strong -fno-math-errno \
        -ffp-contract=off -Wall -Wextra -Werror -Wno-unused-parameter "${arch[@]}" \
        --sysroot="$tools/sysroot" -nostdinc -nostdlib -isystem "$("$cc" -print-file-name=include)" \
        -isystem "$sys/include/$target" -isystem "$sys/include" -I. -include "$src/android-gcc.h" \
        -D__ANDROID__=1 -D__ANDROID_API__=31 -D__ANDROID_MIN_SDK_VERSION__=31 \
        -c "$src/studio.c" -o studio.o
    "$tools/bin/ld.lld" -shared -s --no-undefined --exclude-libs=ALL -z relro -z now \
        -z noexecstack -z text -z max-page-size=16384 -soname libstudio.so \
        "$lib/crtbegin_so.o" studio.o "${runtime[@]}" "$lib/libjnigraphics.so" "$lib/libm.so" \
        "$lib/libc.so" "$lib/crtend_so.o" -o "lib/$abi/libstudio.so"
done
