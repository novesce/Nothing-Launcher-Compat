// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.graphics.Bitmap;

final class Studio {
    static { System.loadLibrary("studio"); }

    static final String[] SUBJECTS={"Terrain","Orbit","Waves","Geometry"};
    static final String[] STYLES={"Ember","Glacier","Orchid","Graphite","Dusk","Bauhaus"};
    static final int[][] PALETTES={
        {0xff371724,0xffffc496,0xffff472d,0xff100c15},
        {0xff122838,0xffe1fff5,0xff58ced4,0xff0d193b},
        {0xff39144c,0xffffc1e5,0xfff568bc,0xff1b143d},
        {0xff101010,0xffefefeb,0xffa6a6ad,0xff15161a},
        {0xff428bea,0xffffdfca,0xffff98a5,0xff311c49},
        {0xff131315,0xfff3edd7,0xffe82d28,0xff4163ad}
    };
    static final String[] EFFECTS={"Original","Atmosphere","Glass","Depth"};

    static native boolean render(Bitmap image,int subject,int seed,int[] palette,
                                 int effect,int strength,float fx,float fy);
}
