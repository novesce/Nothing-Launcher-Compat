// SPDX-License-Identifier: GPL-3.0-only
// Build a local Android DrawInstructions clock. Glyph metrics from Ndot 55.
// Only the host's minute tick changes the four glyph selections. No wakeup alarms.
#include <arpa/inet.h>
#include <cairo-ft.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

// Android RemoteViews draws the atlas by evaluating big-endian float expressions.
// The sign and exponent bits mark a variable or operator ID instead of a literal.
static_assert(sizeof(float) == sizeof(uint32_t));
constexpr int cell = 192;
constexpr int height = 256;
constexpr int width = 832;

static void word(uint32_t n) {
    n = htonl(n);
    if (!fwrite(&n, sizeof n, 1, stdout))
        abort();
}

static void num(float f) {
    uint32_t n;
    memcpy(&n, &f, 4);
    word(n);
}

static float ref(unsigned id) {
    uint32_t n = 0xff800000u | id;
    float f;
    memcpy(&f, &n, 4);
    return f;
}

static unsigned next = 60;
static float expr(const float *x, size_t n) {
    unsigned id = next++;
    putchar(81);
    word(id);
    word(n);
    for (size_t i = 0; i < n; i++)
        num(x[i]);
    return ref(id);
}

#define calc(...) expr((float[]){__VA_ARGS__}, sizeof((float[]){__VA_ARGS__}) / sizeof(float))
#define op(n) ref(0x310000u + (n))
#define ADD op(1)
#define SUB op(2)
#define MUL op(3)
#define MOD op(5)
#define DIV op(4)
#define FLOOR op(14)

static void atlas(const char *file) {
    FT_Library lib;
    FT_Face ft;
    if (FT_Init_FreeType(&lib) || FT_New_Face(lib, file, 0, &ft))
        abort();
    cairo_surface_t *s = cairo_image_surface_create(CAIRO_FORMAT_ARGB32, cell * 12, height);
    cairo_t *cr = cairo_create(s);
    cairo_font_face_t *face = cairo_ft_font_face_create_for_ft_face(ft, FT_LOAD_NO_HINTING);
    cairo_set_font_face(cr, face);
    cairo_set_font_size(cr, 320);
    cairo_set_source_rgb(cr, 1, 1, 1);
    for (int i = 0; i < 11; i++) {
        char t[] = {i == 10 ? ':' : '0' + i, 0};
        cairo_move_to(cr, i * cell, 240);
        cairo_text_path(cr, t);
        cairo_set_line_width(cr, 16);
        cairo_fill_preserve(cr);
        cairo_stroke(cr);
    }
    if (cairo_status(cr) || cairo_surface_write_to_png(s, "build/digits.png"))
        abort();
    cairo_destroy(cr);
    cairo_surface_destroy(s);
    cairo_font_face_destroy(face);
    FILE *f = fopen("build/digits.png", "rb");
    if (!f)
        abort();
    if (fseek(f, 0, SEEK_END))
        abort();
    long size = ftell(f);
    if (size <= 0 || size > UINT32_MAX)
        abort();
    rewind(f);
    putchar(101);
    word(50);
    word(cell * 12);
    word(height);
    word(size);
    for (int ch; (ch = fgetc(f)) != EOF;)
        putchar(ch);
    if (ferror(f) || fclose(f))
        abort();
}

static void digit(float d, float dx, int w) {
    float x = calc(d, cell, MUL), right = calc(x, w, ADD);
    float end = calc(dx, w, ADD);
    putchar(149);
    word(50);
    num(x);
    num(0);
    num(right);
    num(height);
    num(dx);
    num(0);
    num(end);
    num(height);
    word(6);
    num(1);
    word(0);
}

int main(int argc, char **argv) {
    if (argc != 3)
        return 1;
    bool ampm = !strcmp(argv[2], "12");
    if (!ampm && strcmp(argv[2], "24"))
        return 1;
    putchar(0);
    word(1);
    word(0);
    word(0);
    word(width);
    word(height);
    word(0);
    word(0);
    putchar(65);
    word(0);
    word(34);
    word(2);
    word(4);
    atlas(argv[1]);
    putchar(40);
    word(1);
    word(0x10011);
    // Host variable 3 is local minutes since midnight.
    float m = ref(3), h = calc(m, 60, DIV, FLOOR);
    if (ampm)
        h = calc(h, 11, ADD, 12, MOD, 1, ADD);
    float tens = calc(h, 10, DIV, FLOOR);
    // Advance widths from the five-row face. Center hours with 1, 2 or no tens.
    float digits[] = {ampm ? calc(11, 10, tens, MUL, SUB) : tens, calc(h, 10, MOD),
                      calc(m, 60, MOD, 10, DIV, FLOOR), calc(m, 10, MOD)};
    float advance[4], total = 0;
    for (int i = 0; i < 4; i++) {
        float d = digits[i];
        float one = calc(1, d, 1, SUB, op(10), SUB, 0, op(7));
        float four = calc(1, d, 4, SUB, op(10), SUB, 0, op(7));
        float a = calc(211.2f, 96, one, MUL, SUB, 32, four, MUL, SUB);
        if (i == 0 && ampm)
            a = calc(a, tens, MUL);
        advance[i] = a;
        total = calc(total, a, ADD);
    }
    float x = calc(width, total, SUB, 2, DIV, 9.6f, ADD);
    for (int i = 0; i < 4; i++) {
        digit(digits[i], x, cell);
        x = calc(x, advance[i], ADD);
    }
    // Expose the same time with a colon as the accessible description.
    float minutes = calc(m, 60, MOD);
    putchar(135);
    word(120);
    num(h);
    word(2 << 16);
    word(ampm ? 5 : 13);
    putchar(102);
    word(121);
    word(1);
    putchar(58);
    putchar(135);
    word(122);
    num(minutes);
    word(2 << 16);
    word(13);
    putchar(136);
    word(123);
    word(120);
    word(121);
    putchar(136);
    word(124);
    word(123);
    word(122);
    putchar(103);
    word(124);
    return ferror(stdout) != 0;
}
