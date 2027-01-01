// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Catalog entries are small. No image data is retained in the index. */
final class Collection {
    static final String ORIGINALS="Originals", COLORS="Solid colors";
    final List<Art> all=new ArrayList<>();
    final List<String> groups=new ArrayList<>();

    static final class Art {
        final String group, title, asset;
        final int resource, color;
        Art(String group, String title, String asset, int resource, int color) {
            this.group=group; this.title=title; this.asset=asset;
            this.resource=resource; this.color=color;
        }
        String[] collections() {
            if(group.equals("Phone (1) / (2)"))return new String[]{"Phone (1)","Phone (2)"};
            if(group.equals("Phone (2a) / (2a) Plus"))return new String[]{"Phone (2a)","Phone (2a) Plus"};
            if(group.equals("Phone (3a) / (3a) Pro"))return new String[]{"Phone (3a)","Phone (3a) Pro"};
            return new String[]{group};
        }
        boolean solid() {return group.equals(COLORS);}
        InputStream open(Context c) throws IOException {
            return asset!=null ? c.getAssets().open(asset) : c.getResources().openRawResource(resource);
        }
        Bitmap load(Context c, int maxEdge) throws IOException {
            if(solid()) {
                Bitmap b=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888);
                b.eraseColor(color); return b;
            }
            // ImageDecoder uses the file descriptor of the uncompressed asset.
            ImageDecoder.Source src=asset!=null ? ImageDecoder.createSource(c.getAssets(),asset)
                    : ImageDecoder.createSource(c.getResources(),resource);
            return ImageDecoder.decodeBitmap(src,(decoder,info,source)->{
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
                int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                float s=Math.min(1f,(float)maxEdge/Math.max(w,h));
                decoder.setTargetSize(Math.max(1,Math.round(w*s)),Math.max(1,Math.round(h*s)));
            });
        }
    }

    Collection(Context c) throws IOException {
        groups.add(ORIGINALS);
        all.add(new Art(ORIGINALS,"Azuron",null,R.raw.azuron,0));
        all.add(new Art(ORIGINALS,"Embrin",null,R.raw.embrin,0));
        all.add(new Art(ORIGINALS,"Emyl Dark",null,R.raw.emyl_dark,0));
        all.add(new Art(ORIGINALS,"Emyl Light",null,R.raw.emyl_light,0));
        try(BufferedReader in=reader(c,"stock.tsv")) {
            for(String row;(row=in.readLine())!=null;) {
                String[] parts=row.split("\t");
                Art art=new Art(parts[1],parts[2],parts[0],0,0);
                for(String group:art.collections())if(!groups.contains(group))groups.add(group);
                all.add(art);
            }
        }
        groups.add(COLORS);
        try(BufferedReader in=reader(c,"colors.tsv")) {
            for(String row;(row=in.readLine())!=null;) {
                String[] parts=row.split("\t");
                all.add(new Art(COLORS,parts[0],null,0,Color.parseColor("#"+parts[1])));
            }
        }
    }

    private BufferedReader reader(Context c,String file) throws IOException {
        return new BufferedReader(new InputStreamReader(c.getAssets().open(file),"UTF-8"));
    }
}
