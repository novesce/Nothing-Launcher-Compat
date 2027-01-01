// SPDX-License-Identifier: GPL-3.0-only
// One whole bitmap per JNI call. Pixels in memory are Android RGBA_8888.
#include <stdint.h>
#include <math.h>
#include <stdlib.h>
#include <string.h>
#include "model.h"

#if defined(__STRICT_ANSI__) || __STDC_VERSION__ < 202311L
#error "Build the wallpaper renderer in GNU23 mode"
#endif

typedef struct { uint8_t r,g,b,a; } Pixel;
typedef struct { Pixel *pixels; int width, height, pitch; } Image;
static_assert(sizeof(Pixel) == 4);

static inline float unit(float t) { return fminf(1.f, fmaxf(0.f,t)); }
static inline int bound(int n, int size) { return n < 0 ? 0 : n < size ? n : size-1; }
static inline Pixel mix(Pixel a, Pixel b, float t) {
    t=unit(t);
    return (Pixel){a.r+(b.r-a.r)*t+.5f, a.g+(b.g-a.g)*t+.5f, a.b+(b.b-a.b)*t+.5f,255};
}
static inline uint32_t random32(uint32_t *seed) {
    uint32_t x=*seed;
    x ^= x<<13; x ^= x>>17; x ^= x<<5;
    return *seed=x;
}
static inline float next(uint32_t *s) { return (random32(s)>>8)*0x1p-24f; }

static void decode(float out[64],uint32_t *seed) {
    const float *a=codes[random32(seed)%96], *b=codes[random32(seed)%96];
    float z[8], h[24], t=.12f+.76f*next(seed);
    for(int i=0;i<8;i++) z[i]=a[i]+(b[i]-a[i])*t;
    for(int j=0;j<24;j++) {
        float x=hidden[j][8];
        for(int i=0;i<8;i++) x+=hidden[j][i]*z[i];
        h[j]=tanhf(x);
    }
    for(int j=0;j<64;j++) {
        float x=profile[j][24];
        for(int i=0;i<24;i++) x+=profile[j][i]*h[i];
        out[j]=tanhf(x);
    }
}
static inline float curve(const float *y,float p) {
    int i=(int)p;
    float t=p-i, a=y[(i+63)&63], b=y[i&63], c=y[(i+1)&63], d=y[(i+2)&63];
    return b+.5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)));
}
static inline Pixel shade(Pixel p, int grain) {
    return (Pixel){bound(p.r+grain,256),bound(p.g+grain,256),bound(p.b+grain,256),255};
}

// Decode only once per layer. The eight height maps stay hot in L1.
static bool generate(Image dst, int subject, uint32_t seed, const Pixel pal[4]) {
    float shapes[8][64];
    if (!seed) seed=1;
    for(int i=0;i<8;i++) decode(shapes[i], &seed);
    const int w=dst.width, h=dst.height;
    float cx=.22f+.56f*next(&seed), cy=.27f+.12f*next(&seed), phase=next(&seed)*64;
    float *contours=malloc((size_t)w*8*sizeof(float));
    if(!contours) return false;
    for(int x=0;x<w;x++) for(int k=0;k<8;k++)
        contours[x*8+k]=curve(shapes[k],phase+32.f*x/w);
    for(int y=0;y<h;y++) {
        Pixel *row=dst.pixels+y*dst.pitch;
        float v=(y+.5f)/h;
        for(int x=0;x<w;x++) {
            float u=(x+.5f)/w, dx=u-cx, dy=(v-cy)*h/w;
            Pixel c=mix(pal[0],pal[1],v*1.8f);
            if(subject==0) {
                float r2=dx*dx+dy*dy;
                c=mix(c,pal[2],.31f/(1+16*r2));
                c=mix(c,pal[2],(.020f-r2)*w*3+.5f);
                for(int k=0;k<8;k++) {
                    float line=.465f+.067f*k+.106f*contours[x*8+k];
                    float depth=(v-line)*h;
                    if(depth<-.5f) continue;
                    Pixel ridge=mix(pal[1],pal[3],.23f+.10f*k);
                    c=mix(c,mix(ridge,pal[3],(v-line)*1.4f),depth+.5f);
                }
            } else if(subject==1) {
                dy=(v-.51f)*h/w;
                float angle=atan2f(dy,dx)*10.185916f+32.1f;
                float rad=sqrtf(dx*dx+dy*dy)*(1.12f+.24f*curve(shapes[0],angle));
                float bands=rad*8, f=bands-(int)bands;
                Pixel tone=mix(pal[2],pal[3],unit(rad*.99f));
                c=mix(mix(tone,pal[1],.62f*f*f),pal[0],rad*.6f);
                c=mix(c,pal[1],1-f*w*.06f);
            } else {
                float t=v+.18f*contours[x*8]+.08f*contours[x*8+1];
                float line=(t+.4f)*42.f;
                float f=line-floorf(line);
                c=mix(mix(pal[3],pal[2],unit(t*1.8f)),pal[0],t*t);
                c=mix(c,pal[1],.22f*(1-f)+.60f*unit(1-fabsf(f-.5f)*h*.003f));
            }
            row[x]=shade(c,(int)(random32(&seed)>>29)-4);
        }
    }
    free(contours);
    return true;
}

// Three separable box passes approximate a Gaussian. Work on a quarter-size
// grid and interpolate back to full resolution to keep the focus plane sharp.
static void pass(const Pixel *src, Pixel *dst, int n, int count, int radius) {
    int size=2*radius+1;
    for(int j=0;j<count;j++,src+=n) {
        int r=0,g=0,b=0;
        for(int k=-radius;k<=radius;k++) {
            Pixel p=src[bound(k,n)];
            r+=p.r; g+=p.g; b+=p.b;
        }
        for(int i=0;i<n;i++) {
            dst[i*count+j]=(Pixel){r/size,g/size,b/size,255};
            Pixel p=src[bound(i-radius,n)], q=src[bound(i+radius+1,n)];
            r+=q.r-p.r; g+=q.g-p.g; b+=q.b-p.b;
        }
    }
}
static bool blur(Image im,int mode,float strength,float fx,float fy) {
    int w=(im.width+3)/4, h=(im.height+3)/4;
    int radius=1+(int)(fminf(w,h)*strength*.043f);
    Pixel *small=malloc((size_t)w*h*2*sizeof(Pixel));
    if(!small) return false;
    Pixel *tmp=small+w*h;
    for(int y=0;y<h;y++) for(int x=0;x<w;x++) {
        int r=0,g=0,b=0,n=0;
        for(int j=y*4;j<im.height && j<y*4+4;j++)
            for(int i=x*4;i<im.width && i<x*4+4;i++) {
                Pixel p=im.pixels[j*im.pitch+i];
                r+=p.r; g+=p.g; b+=p.b;n++;
            }
        small[y*w+x]=(Pixel){r/n,g/n,b/n,255};
    }
    for(int k=0;k<3;k++) {
        pass(small,tmp,w,h,radius);
        pass(tmp,small,h,w,radius);
    }
    for(int y=0;y<im.height;y++) {
        float dy=((float)y/im.height-fy)*1.55f;
        float v=fmaxf(0,(y-1.5f)*.25f);
        int y0=(int)v*w,y1=bound((int)v+1,h)*w;
        v-=(int)v;
        Pixel *row=im.pixels+y*im.pitch;
        for(int x=0;x<im.width;x++) {
            float u=fmaxf(0,(x-1.5f)*.25f);
            int l=(int)u,r=bound(l+1,w);
            u-=l;
            Pixel p=mix(mix(small[y0+l],small[y0+r],u),mix(small[y1+l],small[y1+r],u),v);
            float dx=(float)x/im.width-fx;
            float f=mode==3?unit((dx*dx+dy*dy-.022f)*7.f):1.f;
            row[x]=mix(row[x],p,f*unit(strength*6));
        }
    }
    free(small);
    return true;
}

static bool glass(Image im,float strength) {
    int w=im.width,period=w/16+1;
    Pixel *scratch=malloc((size_t)w*sizeof(Pixel));
    if(!scratch) return false;
    for(int y=0;y<im.height;y++) {
        Pixel *row=im.pixels+im.pitch*y;
        memcpy(scratch,row,w*sizeof(Pixel));
        for(int x=0;x<w;x++) {
            float u=((x%period)+.5f)*2/period-1;
            float sx=x-strength*period*u*(.20f+.21f*u*u);
            sx=fmaxf(0,fminf(w-1,sx));
            Pixel c=mix(scratch[(int)sx],scratch[bound((int)sx+1,w)],sx-(int)sx);
            row[x]=shade(c,(int)(strength*(16*u+34*u*u*u*u)));
        }
    }
    free(scratch);
    return true;
}

static void geometric(Image im, uint32_t seed, const Pixel pal[4]) {
    int n=2+seed%3, tile=(im.width+n-1)/n;
    for (int y=0;y<im.height;y++) {
        for (int x=0;x<im.width;x++) {
            uint32_t key=seed+(x/tile)*49157u+(y/tile)*54323u;
            unsigned shape=random32(&key);
            float u=(x%tile+.5f)/tile, v=(y%tile+.5f)/tile;
            if(shape&1) u=1-u;
            if(shape&2) v=1-v;
            unsigned i=(shape>>8)&3;
            float r=sqrtf(u*u+v*v);
            float field;
            switch((shape>>4)&3) {
                case 0: field=u+v-1; break;
                case 1: field=1-r; break;
                case 2: field=.21f-(u-.5f)*(u-.5f)-(v-.5f)*(v-.5f); break;
                default: field=.125f-fabsf(.75f-r); break;
            }
            im.pixels[im.pitch*y+x]=mix(pal[i],pal[(i+1+(shape>>10)%3)%4],field*tile+.5f);
        }
    }
}

#ifdef __ANDROID__
#include <android/bitmap.h>
#include <jni.h>

#if defined(__i386__)
[[noreturn]] extern void __stack_chk_fail(void);
[[noreturn, gnu::visibility("hidden"), gnu::no_stack_protector]]
void __stack_chk_fail_local(void) { __stack_chk_fail(); }
#endif

JNIEXPORT jboolean JNICALL Java_local_port_dotwalls_Studio_render(
    JNIEnv *env, jclass cls, jobject bitmap, jint kind, jint seed, jintArray palette,
    jint effect, jint strength, jfloat fx, jfloat fy) {
    AndroidBitmapInfo info;
    void *raw=nullptr;
    if (!bitmap || AndroidBitmap_getInfo(env,bitmap,&info)!=0 ||
        info.format!=ANDROID_BITMAP_FORMAT_RGBA_8888 || !info.width || !info.height ||
        info.width>4096 || info.height>4096 || info.stride%4 ||
        info.stride<info.width*4 || info.stride>65536 || kind < -1 || kind>3 ||
        effect<0 || effect>3 || strength<0 || strength>100 || !isfinite(fx) || !isfinite(fy))
        return false;
    Pixel pal[4];
    if(kind>=0) {
        jint p[4];
        if (!palette || (*env)->GetArrayLength(env,palette)!=4) return false;
        (*env)->GetIntArrayRegion(env,palette,0,4,p);
        if ((*env)->ExceptionCheck(env)) return false;
        for(int i=0;i<4;i++) {
            uint32_t c=p[i];
            pal[i]=(Pixel){c>>16,c>>8,c,255};
        }
    }
    if(AndroidBitmap_lockPixels(env,bitmap,&raw)!=0) return false;
    Image im={raw,info.width,info.height,info.stride/4};
    bool ok=true;
    if(kind==3) geometric(im,seed,pal);
    else if(kind>=0) ok=generate(im,kind,seed,pal);
    if(ok && effect && strength)
        ok=effect==2 ? glass(im,strength*.01f) : blur(im,effect,strength*.01f,unit(fx),unit(fy));
    return AndroidBitmap_unlockPixels(env,bitmap)==0 && ok;
}
#endif
