// SPDX-License-Identifier: GPL-3.0-only
#include <assert.h>
#include <stdio.h>
#include "../wallpapers/studio.c"

static void check(int width, int height) {
    const Pixel palette[4]={{40,10,29,255},{252,177,134,255},{255,77,28,255},{26,16,8,255}};
    const int pitch=width+7;
    size_t size=(size_t)pitch*height*sizeof(Pixel);
    Image a={calloc(1,size),width,height,pitch}, b={calloc(1,size),width,height,pitch};
    assert(a.pixels && b.pixels);
    for (int kind=0;kind<4;kind++) {
        if(kind==3) geometric(a,42,palette);
        else {
            assert(generate(a,kind,42,palette));
            assert(generate(b,kind,42,palette));
            assert(!memcmp(a.pixels,b.pixels,size));
            assert(generate(b,kind,43,palette));
            if(width>10) assert(memcmp(a.pixels,b.pixels,size));
        }
        for(int y=0;y<height;y++) for(int x=0;x<width;x++) assert(a.pixels[y*pitch+x].a==255);
        memcpy(b.pixels,a.pixels,size);
        assert(glass(b,1));
        assert(blur(b,1,1,0,0));
        if(width>10)assert(memcmp(a.pixels,b.pixels,size));
        memcpy(b.pixels,a.pixels,size);
        assert(blur(b,3,1,.5f,.5f));
        if(width>10) {
            int center=(height/2)*pitch+width/2;
            assert(!memcmp(b.pixels+center,a.pixels+center,sizeof(Pixel)));
        }
        for(int y=0;y<height;y++)for(int x=width;x<pitch;x++)
            assert(!a.pixels[y*pitch+x].a && !b.pixels[y*pitch+x].a);
    }
    free(a.pixels);free(b.pixels);
}
int main(void) {
    check(1,1); check(3,4); check(59,17); check(401,889); check(720,1280);
    puts("Studio generation, deterministic seeds, effects, focus and stride tests passed.");
}
