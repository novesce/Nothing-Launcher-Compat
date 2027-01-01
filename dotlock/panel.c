// SPDX-License-Identifier: GPL-3.0-only
// Generate Android vectors from the locally supplied walking tile.
// Discrete trail levels keep runtime update payloads small on the phone.
#include <stdio.h>
#include <string.h>

constexpr int maxstep = 16;

static void dot(FILE *f, int x, int y, int r, const char *color) {
    fprintf(f,
            "<path android:fillColor=\"#%s\" android:pathData=\"M%d,%dm-%d,0a%d,%d 0,1 0,%d "
            "0a%d,%d 0,1 0,-%d 0\"/>\n",
            color, x, y, r, r, r, 2 * r, r, r, 2 * r);
}

int main(int argc, char **argv) {
    if (argc != 2)
        return 1;
    FILE *source = fopen(argv[1], "r");
    if (!source)
        return 1;
    // aapt2 prints both the resolved and raw forms on one line. Read the first
    // value only, ignoring the rectangular clip path in the source vector.
    constexpr int points = 18;
    int x[points], y[points], n = 0;
    char line[1024];
    while (fgets(line, sizeof line, source)) {
        char *p = strstr(line, ":pathData");
        if (!p || !(p = strstr(p, "=\"M")))
            continue;
        int a, b, len = 0;
        if (sscanf(p + 3, "%d,%dm2,0a2,2 %n", &a, &b, &len) != 2 || !len)
            continue;
        if (n == points || a < 2 || a > 22 || b < 2 || b > 34)
            return 2;
        for (int k = 0; k < n; k++)
            if (a == x[k] && b == y[k])
                return 2;
        x[n] = a;
        y[n++] = b;
    }
    if (ferror(source) || fclose(source) || n != points) {
        fprintf(stderr, "Expected %d walking dots in aapt2 XML output, got %d\n", points, n);
        return 2;
    }
    for (int i = 0; i <= maxstep + 1; i++) {
        char path[80];
        snprintf(path, sizeof path, "res/drawable/trail_%02d.xml", i);
        FILE *f = fopen(path, "w");
        if (!f)
            return 3;
        fputs("<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" "
              "android:width=\"160dp\" android:height=\"160dp\" android:viewportWidth=\"180\" "
              "android:viewportHeight=\"180\">\n",
              f);
        bool pending = i > maxstep;
        int left = pending ? 78 : 9 + 9 * i;
        for (int j = 0; j <= maxstep; j++) {
            int a = 21 + 9 * j;
            if (a >= left - 3 && a <= left + 27)
                continue;
            dot(f, a, 90, 2, pending ? "656565" : j < i ? "FFFFFF" : "858585");
        }
        for (int k = 0; k < n; k++)
            dot(f, left + x[k], 72 + y[k], 2, "FFFFFF");
        fputs("</vector>\n", f);
        if (fclose(f))
            return 4;
    }
    return 0;
}
