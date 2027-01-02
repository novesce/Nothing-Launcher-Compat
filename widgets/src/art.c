// SPDX-License-Identifier: GPL-3.0-only
// Build-time artwork. All vectors share a 100-unit square coordinate system.
#include <math.h>
#include <stdio.h>
#include <stdlib.h>

static constexpr double rad = 3.14159265358979323846 / 180;
static const char *const ink = "@color/ink";
static const char *const muted = "@color/muted";
static const char *const accent = "@color/accent";
static const char *const paper = "@color/paper";

static FILE *out;

static void begin(const char *name, int dp) {
    char path[128];
    int len = snprintf(path, sizeof path, "res/drawable/%s.xml", name);
    if (len < 0 || (size_t)len >= sizeof path)
        exit(EXIT_FAILURE);
    out = fopen(path, "w");
    if (!out) {
        perror(path);
        exit(EXIT_FAILURE);
    }
    fprintf(out, "<vector xmlns:android=\"http://schemas.android.com/apk/res/android\" "
                 "android:width=\"%ddp\" android:height=\"%ddp\" "
                 "android:viewportWidth=\"100\" android:viewportHeight=\"100\">\n", dp, dp);
}

static void end(void) {
    fputs("</vector>\n", out);
    if (ferror(out) || fclose(out) != 0) {
        perror("writing vector");
        exit(EXIT_FAILURE);
    }
}

static void fill(const char *color, const char *path) {
    fprintf(out, " <path android:fillColor=\"%s\" android:pathData=\"%s\"/>\n", color, path);
}

static void stroke(const char *color, double width, const char *path) {
    fprintf(out, " <path android:strokeColor=\"%s\" android:strokeWidth=\"%.2f\" "
                 "android:strokeLineCap=\"round\" android:strokeLineJoin=\"round\" "
                 "android:pathData=\"%s\"/>\n", color, width, path);
}

static void dot(const char *color, double x, double y, double r) {
    char path[128];
    snprintf(path, sizeof path, "M%.2f,%.2f a%.2f,%.2f 0 1,0 %.2f,0 a%.2f,%.2f 0 1,0 %.2f,0 Z",
             x - r, y, r, r, 2 * r, r, r, -2 * r);
    fill(color, path);
}

static void ray(const char *color, double width, double x, double y,
                double angle, double from, double to) {
    double dx = sin(angle * rad), dy = -cos(angle * rad);
    char path[80];
    snprintf(path, sizeof path, "M%.2f,%.2f L%.2f,%.2f",
             x + from * dx, y + from * dy, x + to * dx, y + to * dy);
    stroke(color, width, path);
}

static void clocks(void) {
    begin("disc", 172);
    dot(paper, 50, 50, 50);
    for (int a = 0; a < 360; a += 30)
        dot(muted, 50 + 44 * sin(a * rad), 50 - 44 * cos(a * rad),
            a % 90 ? 1.1 : 2.3);
    end();
    // Android rotates each hand around the drawable's center.
    begin("hour", 172);
    ray(ink, 9, 50, 50, 0, 0, 23);
    end();
    begin("minute", 172);
    ray(muted, 4, 50, 50, 0, -5, 36);
    end();
    // The platform rotates this layer clockwise from twelve. Keep the dot
    // between the minute hand and tick marks so it stays visible at every angle.
    begin("second", 172);
    dot(accent, 50, 10, 2.25);
    end();

    begin("icon", 72);
    fill("#171719", "M0,0 H100 V100 H0 Z");
    for (int a = 0; a < 360; a += 30)
        dot("#EEEEEE", 50 + 36 * sin(a * rad), 50 - 36 * cos(a * rad), 2.5);
    stroke("#FFFFFF", 6, "M36,40 L50,50 70,36");
    dot("#FF6257", 50, 50, 5);
    end();
}

static void compass(const char *name, bool ticks, bool pointer, bool small) {
    begin(name, 172);
    if (ticks) {
        int step = small ? 30 : 5;
        for (int a = 0; a < 360; a += step) {
            bool major = a % 30 == 0;
            ray(!a ? accent : major ? ink : muted, small ? 3 : major ? 1.4 : .7,
                50, 50, a, major ? 37 : 41, 44);
        }
    }
    if (pointer) {
        if (ticks)
            fputs(" <group android:pivotX=\"50\" android:pivotY=\"50\" "
                  "android:rotation=\"32\" android:scaleX=\"0.68\" android:scaleY=\"0.68\">\n", out);
        fill(accent, "M50,3 L67,50 H33 Z");
        fill(ink, "M50,97 L33,50 H67 Z");
        dot(paper, 50, 50, 6);
        if (ticks)
            fputs(" </group>\n", out);
    }
    end();
}

static void breathing(const char *name, int petals) {
    begin(name, 172);
    for (int i = 0; i < 72; ++i) {
        double a = i * 5 * rad;
        double radius = 34 + 10 * cos(petals * a);
        dot(ink, 50 + radius * sin(a), 50 - radius * cos(a), 1.45);
    }
    for (int i = 0; i < petals; ++i) {
        double a = i * 360.0 / petals * rad;
        dot(muted, 50 + 17 * sin(a), 50 - 17 * cos(a), 4);
    }
    dot(accent, 50, 50, 6);
    end();
}

static void controls(void) {
    begin("choose_photo", 96);
    dot(accent, 63, 34, 7);
    stroke(ink, 4, "M20,65 L38,43 55,63 66,51 80,68 H20");
    end();
    begin("music", 84);
    fill(ink, "M32,25 L76,14 V68 H69 V33 L39,41 V76 H32 Z");
    dot(accent, 29, 76, 10);
    dot(ink, 66, 68, 10);
    end();
    begin("play", 32);
    fill(ink, "M24,12 L86,50 24,88 Z");
    end();
    begin("previous", 32);
    fill(ink, "M76,17 L26,50 76,83 Z M13,17 H25 V83 H13 Z");
    end();
    begin("next", 32);
    fill(ink, "M24,17 L74,50 24,83 Z M87,17 H75 V83 H87 Z");
    end();
}

static void sun(double x, double y, double r) {
    dot(accent, x, y, r);
    for (int a = 0; a < 360; a += 45)
        ray(ink, 5, x, y, a, 1.46 * r, 1.92 * r);
}

static void cloud(void) {
    const char *path = "M26,62 C4,62 4,34 23,32 C32,5 70,9 73,32 C95,31 98,62 75,62 Z";
    fill(paper, path);
    stroke(ink, 6, path);
}

static void weather(void) {
    begin("ic_sunny", 40);
    sun(50, 50, 21);
    end();
    begin("ic_clear_night", 40);
    fill(ink, "M64,10 C37,32 55,66 88,61 A39,39 0 1,1 64,10 Z");
    dot(accent, 73, 29, 6);
    end();
    begin("ic_partly_sunny", 40);
    sun(68, 30, 13);
    fputs(" <group android:translateY=\"21\">\n", out);
    cloud();
    fputs(" </group>\n", out);
    end();
    begin("ic_cloudy_night", 40);
    fill(ink, "M73,4 Q56,36 92,33 A23,23 0 1,1 73,4 Z");
    fputs(" <group android:translateY=\"21\">\n", out);
    cloud();
    fputs(" </group>\n", out);
    end();
    begin("ic_cloudy", 40);
    fputs(" <group android:translateY=\"12\">\n", out);
    cloud();
    fputs(" </group>\n", out);
    end();
    begin("ic_fog", 40);
    stroke(ink, 6, "M24,24 H76 M10,41 H61 M74,41 H90 M14,58 H35 M48,58 H86 M24,75 H76");
    end();
    begin("ic_rainy", 40);
    cloud();
    stroke(ink, 6, "M32,73 l-6,13 M52,73 l-6,13 M72,73 l-6,13");
    end();
    begin("ic_sleet", 40);
    cloud();
    stroke(ink, 6, "M32,73 l-6,13 M72,73 l-6,13");
    dot(ink, 49, 80, 5);
    end();
    begin("ic_snow", 40);
    for (int a = 0; a < 360; a += 60) {
        ray(ink, 5, 50, 50, a, 0, 41);
        double x = 50 + 22 * sin(a * rad), y = 50 - 22 * cos(a * rad);
        ray(ink, 5, x, y, a - 52, 0, 14);
        ray(ink, 5, x, y, a + 52, 0, 14);
    }
    end();
    begin("ic_thunderstorms", 40);
    cloud();
    fill(accent, "M53,37 L30,73 H48 L43,96 70,59 H52 L61,37 Z");
    end();
}

int main(void) {
    clocks();
    compass("scale_ticks", true, false, false);
    compass("compass_arrow", false, true, false);
    compass("compass_face", true, true, false);
    compass("compass_small", true, true, true);
    breathing("breath_calm", 3);
    breathing("breath_focus", 4);
    breathing("breath_relax", 6);
    controls();
    weather();
    return EXIT_SUCCESS;
}
