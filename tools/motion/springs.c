// SPDX-License-Identifier: GPL-3.0-only
// Build the two unit responses once on the host. No device-native ABI or JNI.
#include <math.h>
#include <stdio.h>
#include <stdlib.h>

static constexpr int duration_ms = 500;
static constexpr int spacing_ms = 1;

static inline double response(double stiffness, double ms) {
    const double x = sqrt(stiffness) * (ms * .001);
    return 1.0 - (1.0 + x) * exp(-x);
}

static void emit(const char *name, double stiffness) {
    printf("  static final float[] %s = {\n", name);
    float prev = 0;
    for (int t = 0; t <= duration_ms; t += spacing_ms) {
        const float value = (float)response(stiffness, t);
        if (!isfinite(value) || value < prev || value > 1 || (t == 0 && value != 0))
            exit(EXIT_FAILURE);
        // Bound the maximum interpolation error to < 0.20 px over 4096 px.
        if (t) {
            for (int j = 1; j < 16; j++) {
                const double f = j / 16.0;
                const double error = prev + f * (value - prev) -
                    response(stiffness, t - (1 - f) * spacing_ms);
                if (fabs(error) * 4096 > .2)
                    exit(EXIT_FAILURE);
            }
        }
        printf("    %af,\n", (double)value);
        prev = value;
    }
    puts("  };");
}

int main(void) {
    puts("package local.port.motion;\nfinal class Springs {");
    printf("  static final int DURATION = %d;\n", duration_ms);
    emit("POSITION", 300);
    emit("SIZE", 363);
    puts("}");
    return fflush(stdout) == 0 ? EXIT_SUCCESS : EXIT_FAILURE;
}
