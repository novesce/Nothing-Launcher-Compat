// SPDX-License-Identifier: GPL-3.0-only
// Bionic's Clang annotations aren't supported by GCC. Keep API 31 declarations.
#pragma once
#if !defined(__ANDROID__) || !defined(__GNUC__) || defined(__clang__)
#error "Use GCC with the Android NDK sysroot"
#endif
#undef _FORTIFY_SOURCE
#define BIONIC_IOCTL_NO_SIGNEDNESS_OVERLOAD 1
#define _Nonnull
#define _Nullable
#define _Null_unspecified
#include <android/versioning.h>
#undef __BIONIC_AVAILABILITY
#define __BIONIC_AVAILABILITY(...)
#include <sys/cdefs.h>
#undef __strftimelike
#define __strftimelike(index)
