// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Picker extends Activity {
    private static final int PICK_IMAGE=1, LIVE=2, CUSTOM=-1, CREATE=-2;
    private static final int PAPER=0xfff5f5f5, INK=0xff141414, CARD=0xff2c2c2e, RED=0xfffc493d;
    private static final String PICK_DOWNLOADS="local.port.dotwalls.PICK_DOWNLOADS";
    private static final AtomicBoolean APPLYING=new AtomicBoolean();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ExecutorService loader=Executors.newFixedThreadPool(2);
    private final LruCache<Collection.Art,Bitmap> thumbs=new LruCache<Collection.Art,Bitmap>(8*1024*1024) {
        @Override protected int sizeOf(Collection.Art key,Bitmap value) {return value.getAllocationByteCount();}
    };
    private final ArrayList<Collection.Art> choices=new ArrayList<>();
    private Collection catalog;
    private LinearLayout root, controls;
    private GridView gallery;
    private Button filter,apply;
    private TextView count, info;
    private ImageView image;
    private Future<?> pending;
    private final Runnable updateEffect=this::render;
    private Uri custom;
    private Bitmap source,preview;
    private boolean editing;
    private int group,selected,subject,style,seed=42,effect,strength=64,token,scroll;
    private float focusX=.5f,focusY=.5f;

    private int dp(int n) {return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout.LayoutParams lp(int w,int h,float weight) {return new LinearLayout.LayoutParams(w,h,weight);}
    private LinearLayout row() {
        LinearLayout r=new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL); return r;
    }
    private TextView label(String text, int size) {
        TextView t=new TextView(this);
        t.setText(text); t.setTextColor(PAPER); t.setTextSize(size);
        t.setSingleLine(); t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    private GradientDrawable shape(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setCornerRadius(dp(radius)); d.setColor(color);
        return d;
    }
    private Button button(String text,int bg,int fg,Runnable action) {
        Button b=new Button(this);
        b.setAllCaps(false); b.setText(text); b.setTextSize(15); b.setTextColor(fg);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setSingleLine(); b.setEllipsize(TextUtils.TruncateAt.END);
        b.setPadding(dp(6),0,dp(6),0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x50808080),shape(bg,30),null));
        b.setOnClickListener(v->action.run());
        return b;
    }
    private void message(String text) {Toast.makeText(this,text,Toast.LENGTH_LONG).show();}
    private void header(String text) {
        root.removeAllViews();
        LinearLayout top=row();
        TextView title=label(text,23);
        title.setTypeface(getResources().getFont(R.font.dots));
        top.addView(title,lp(0,-2,1));
        Button close=button("×",CARD,PAPER,this::back);
        close.setContentDescription(editing?"Back to wallpapers":"Close"); close.setTextSize(25);
        top.addView(close,lp(dp(48),dp(48),0));
        root.addView(top,lp(-1,dp(60),0));
    }
    private void back() {
        if(editing) library(); else finish();
    }
    @Override public void onBackPressed() {back();}

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {catalog=new Collection(this);}
        catch(IOException e) {message("Wallpaper catalog unavailable");finish();return;}
        root=row(); root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((v,w)->{
            Insets i=w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(16)+i.left,dp(6)+i.top,dp(16)+i.right,dp(12)+i.bottom);
            return w;
        });
        setContentView(root);
        if(state!=null) {
            group=state.getInt("group"); scroll=state.getInt("scroll");
            effect=state.getInt("effect"); strength=state.getInt("strength");
            seed=state.getInt("seed"); subject=state.getInt("subject"); style=state.getInt("style");
            focusX=state.getFloat("x"); focusY=state.getFloat("y"); custom=state.getParcelable("uri");
            if(state.getBoolean("editing")) {
                filterChoices(); edit(state.getInt("selection")); return;
            }
        }
        library();
        if(state!=null) return;
        Intent intent=getIntent();
        String action=intent.getAction();
        if(Intent.ACTION_SEND.equals(action)||Intent.ACTION_ATTACH_DATA.equals(action)) {
            Object stream=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            importImage(stream instanceof Uri?(Uri)stream:intent.getData());
        } else if(PICK_DOWNLOADS.equals(action)) openDownloads();
    }
    private void library() {
        root.removeCallbacks(updateEffect);
        editing=false; ++token;
        if(pending!=null) pending.cancel(false);
        if(image!=null) image.setImageDrawable(null);
        image=null; preview=source=null; controls=null; apply=null; info=null;
        header("WALLPAPERS");
        LinearLayout actions=row();
        actions.addView(button("Wallpaper Studio",PAPER,INK,()->{
            seed=ThreadLocalRandom.current().nextInt(); start(CREATE);
        }),lp(0,dp(50),1.2f));
        actions.addView(new Space(this),lp(dp(10),1,0));
        Button downloads=button("Downloads",CARD,PAPER,this::openDownloads);
        downloads.setContentDescription("Choose from Downloads");
        actions.addView(downloads,lp(0,dp(50),1));
        root.addView(actions,lp(-1,dp(68),0));
        LinearLayout bar=row();
        filter=button("",INK,PAPER,this::selectGroup);
        filter.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        filter.setTextSize(18); filter.setPadding(0,0,0,0);
        count=label("",15); count.setTextColor(0xffc5c5c5);
        bar.addView(filter,lp(0,dp(48),1)); bar.addView(count,lp(-2,-2,0));
        root.addView(bar,lp(-1,dp(56),0));
        gallery=new GridView(this);
        gallery.setColumnWidth(dp(142)); gallery.setNumColumns(GridView.AUTO_FIT);
        gallery.setHorizontalSpacing(dp(12)); gallery.setVerticalSpacing(dp(14));
        gallery.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gallery.setOnItemClickListener((g,v,pos,id)->start(pos));
        root.addView(gallery,lp(-1,0,1));
        refresh();
    }
    private void selectGroup() {
        ArrayList<String> labels=new ArrayList<>(catalog.groups);
        labels.add(0,"All wallpapers");
        new AlertDialog.Builder(this).setTitle("Collections")
                .setSingleChoiceItems(labels.toArray(new String[0]),group,(d,i)->{
                    d.dismiss(); group=i; scroll=0; refresh();
                }).show();
    }
    private void filterChoices() {
        choices.clear();
        for(Collection.Art a:catalog.all)
            if(group==0||java.util.Arrays.asList(a.collections()).contains(catalog.groups.get(group-1))) choices.add(a);
    }
    private void refresh() {
        filterChoices();
        filter.setText((group==0?"All wallpapers":catalog.groups.get(group-1))+"  ⌄");
        count.setText(Integer.toString(choices.size()));
        gallery.setAdapter(new Tiles());
        gallery.setSelection(scroll);
    }
    private final class Tiles extends BaseAdapter {
        public int getCount() {return choices.size();}
        public Collection.Art getItem(int i) {return choices.get(i);}
        public long getItemId(int i) {return i;}
        public View getView(int pos,View old,ViewGroup parent) {
            LinearLayout tile=(LinearLayout)old;
            if(tile==null) {
                tile=row(); tile.setOrientation(LinearLayout.VERTICAL);
                ImageView cover=new ImageView(Picker.this);
                cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cover.setBackground(shape(CARD,20)); cover.setClipToOutline(true);
                tile.addView(cover,lp(-1,dp(235),0));
                TextView caption=label("",14); caption.setGravity(Gravity.CENTER);
                tile.addView(caption,lp(-1,dp(30),0));
            }
            Collection.Art a=getItem(pos);
            ImageView cover=(ImageView)tile.getChildAt(0);
            TextView text=(TextView)tile.getChildAt(1);
            String title=a.solid() || a.group.equals(Collection.ORIGINALS)?a.title:
                    (group==0?a.group.replace(" Community Edition"," CE")+" · ":"Wallpaper ")+a.title;
            text.setText(title); text.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            tile.setContentDescription(title);
            cover.setTag(a);
            int height=dp(a.solid()?110:235);
            if(cover.getLayoutParams().height!=height)cover.setLayoutParams(lp(-1,height,0));
            cover.setImageDrawable(null);
            if(a.solid()) {
                cover.setImageDrawable(new android.graphics.drawable.ColorDrawable(a.color));
            } else {
                Bitmap hit=thumbs.get(a);
                if(hit!=null) cover.setImageBitmap(hit);
                else if(!loader.isShutdown()) loader.execute(()->{
                    if(Thread.currentThread().isInterrupted()) return;
                    try {
                        Bitmap b=thumbs.get(a);
                        if(b==null) { b=a.load(Picker.this,512); thumbs.put(a,b); }
                        Bitmap ready=b;
                        runOnUiThread(()->{if(cover.getTag()==a && !isDestroyed()) cover.setImageBitmap(ready);});
                    } catch(IOException | RuntimeException ignored) {
                        // The full preview reports an error and never enables Apply on failure.
                    }
                });
            }
            return tile;
        }
    }
    private void openDownloads() {
        // DocumentsUI grants access to the selected file only, including on
        // devices with scoped storage. The task owns the temporary URI grant.
        Uri downloads=DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents","primary:Download");
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI,downloads);
        try {
            startActivityForResult(intent,PICK_IMAGE);
        } catch (ActivityNotFoundException | SecurityException missing) {
            try {
                startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),PICK_IMAGE);
            } catch (ActivityNotFoundException | SecurityException unavailable) {
                Toast.makeText(this,"Open My Files and share an image with Dot Wallpapers.",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code==LIVE) {Drift.finishPreview(this,result==RESULT_OK);return;}
        if (code==PICK_IMAGE && result==RESULT_OK && data!=null) importImage(data.getData());
    }

    private void importImage(Uri uri) {
        if(uri==null||!"content".equals(uri.getScheme())) {message("Choose an image file.");return;}
        custom=uri; start(CUSTOM);
    }
    private void start(int index) {
        if(!editing) scroll=gallery.getFirstVisiblePosition();
        effect=0; focusX=focusY=.5f;
        edit(index);
    }
    private void edit(int index) {
        editing=true; selected=index; source=null; preview=null;
        gallery=null; filter=null; count=null;
        header(selected==CREATE?"STUDIO":"PREVIEW");
        ScrollView area=new ScrollView(this);
        area.setVerticalScrollBarEnabled(false); area.setFillViewport(true);
        LinearLayout body=row(); body.setOrientation(LinearLayout.VERTICAL);
        area.addView(body);
        root.addView(area,lp(-1,0,1));
        image=new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        body.addView(image,lp(-1,dp(250),1));
        info=label("",14); info.setGravity(Gravity.CENTER); info.setTextColor(0xffcccccc);
        info.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        info.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(info,lp(-1,dp(35),0));
        controls=row(); controls.setOrientation(LinearLayout.VERTICAL);
        body.addView(controls,lp(-1,-2,0));
        LinearLayout bottom=row();
        if(selected>=0) arrow(bottom,-1);
        apply=button("Set wallpaper",PAPER,INK,this::choose);
        bottom.addView(apply,lp(0,dp(52),1));
        if(selected>=0) arrow(bottom,1);
        root.addView(bottom,lp(-1,dp(66),0));
        GestureDetector gestures=new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onSingleTapUp(MotionEvent e) {
                if(effect!=3 || preview==null) return false;
                float[] p={e.getX(),e.getY()};
                Matrix inverse=new Matrix();
                if(!image.getImageMatrix().invert(inverse)) return false;
                inverse.mapPoints(p);
                Rect bounds=image.getDrawable().getBounds();
                if(!bounds.contains((int)p[0],(int)p[1]))return false;
                focusX=p[0]/bounds.width();focusY=p[1]/bounds.height();render();return true;
            }
            @Override public boolean onFling(MotionEvent a,MotionEvent b,float vx,float vy) {
                if(selected<0||a==null||Math.abs(vx)<=Math.abs(vy)||Math.abs(b.getX()-a.getX())<dp(34))return false;
                move(vx<0?1:-1);return true;
            }
        });
        image.setOnTouchListener((v,e)->gestures.onTouchEvent(e));
        options();
        if(selected==CUSTOM) loadPhoto(); else render();
    }
    private void arrow(LinearLayout bottom,int by) {
        Button b=button(by<0?"‹":"›",CARD,PAPER,()->move(by));
        b.setContentDescription(by<0?"Previous wallpaper":"Next wallpaper"); b.setTextSize(30);
        LinearLayout.LayoutParams p=lp(dp(52),dp(52),0);
        p.setMargins(by<0?0:dp(10),0,by<0?dp(10):0,0); bottom.addView(b,p);
    }
    private void move(int by) {
        selected=Math.floorMod(selected+by,choices.size());
        focusX=focusY=.5f;
        if(choices.get(selected).solid())effect=0;
        image.setImageDrawable(null); options(); render();
    }
    private void options() {
        controls.removeAllViews();
        if(selected==CREATE) {
            LinearLayout studio=row();
            Button sub=button(Studio.SUBJECTS[subject],CARD,PAPER,()->select(true));
            Button palette=button(Studio.STYLES[style],CARD,PAPER,()->select(false));
            sub.setContentDescription("Subject, "+sub.getText());palette.setContentDescription("Palette, "+palette.getText());
            studio.addView(sub,lp(0,dp(48),1));studio.addView(new Space(this),lp(dp(6),0,0));
            studio.addView(palette,lp(0,dp(48),1));studio.addView(new Space(this),lp(dp(6),0,0));
            studio.addView(button("Generate",RED,INK,()->{seed=ThreadLocalRandom.current().nextInt();render();}),lp(0,dp(48),1));
            controls.addView(studio,lp(-1,dp(58),0));
        }
        if(selected>=0 && choices.get(selected).solid())return;
        HorizontalScrollView strip=new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout effects=row();
        for(int i=0;i<Studio.EFFECTS.length;i++) {
            int option=i;
            Button b=button(Studio.EFFECTS[i],effect==i?PAPER:CARD,effect==i?INK:PAPER,
                    ()->{effect=option; options(); render();});
            b.setSelected(i==effect); b.setTextSize(14); b.setPadding(dp(12),0,dp(12),0);
            LinearLayout.LayoutParams p=lp(-2,dp(48),0); if(i>0)p.leftMargin=dp(5);
            effects.addView(b,p);
            if(effect==i)strip.post(()->strip.scrollTo(b.getRight()-strip.getWidth(),0));
        }
        strip.addView(effects);
        controls.addView(strip,lp(-2,dp(52),0));
        if(effect!=0) {
            LinearLayout intensity=row();
            SeekBar bar=new SeekBar(this);bar.setMax(100);bar.setProgress(strength);
            bar.setContentDescription("Effect intensity");
            TextView amount=label(strength+"%",14);amount.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int value,boolean user) {
                    if(user) {
                        strength=value;amount.setText(value+"%");
                        apply.setEnabled(false);
                        root.removeCallbacks(updateEffect);
                        root.postDelayed(updateEffect,45);
                    }
                }
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){render();}
            });
            intensity.addView(bar,lp(0,dp(48),1)); intensity.addView(amount,lp(dp(48),dp(48),0));
            controls.addView(intensity,lp(-1,-2,0));
        }
    }
    private void select(boolean which) {
        new AlertDialog.Builder(this).setTitle(which?"Subject":"Palette")
                .setSingleChoiceItems(which?Studio.SUBJECTS:Studio.STYLES,which?subject:style,(d,i)->{
                    d.dismiss(); if(which)subject=i;else style=i;options(); render();
                }).show();
    }

    private Rect screen() {
        Rect r=getWindowManager().getMaximumWindowMetrics().getBounds();
        float ratio=Math.min(1f,Math.min(3200f/Math.max(r.width(),r.height()),
                (float)Math.sqrt(4800000.0/Math.max(1,r.width()*r.height()))));
        return new Rect(0,0,Math.max(1,Math.round(r.width()*ratio)),Math.max(1,Math.round(r.height()*ratio)));
    }
    private void loadPhoto() {
        final int request=++token;
        Uri uri=custom;
        Rect size=screen();
        apply.setEnabled(false);info.setText("Loading image…");
        worker.execute(()->{
            try {
                Bitmap decoded=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),
                        (d,i,s)->{
                            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                            int w=i.getSize().getWidth(),h=i.getSize().getHeight();
                            float cover=Math.max((float)size.width()/w,(float)size.height()/h);
                            float scale=Math.min(Math.min(1f,cover),4096f/Math.max(w,h));
                            w=Math.max(1,Math.round(w*scale));h=Math.max(1,Math.round(h*scale));
                            d.setTargetSize(w,h);
                            float fit=Math.min((float)w/size.width(),(float)h/size.height());
                            int cw=Math.round(size.width()*fit),ch=Math.round(size.height()*fit);
                            int x=(w-cw)/2,y=(h-ch)/2;
                            d.setCrop(new Rect(x,y,x+Math.max(1,cw),y+Math.max(1,ch)));
                        });
                runOnUiThread(()->{if(request==token&&!isDestroyed()){source=decoded;render();}});
            } catch(IOException|RuntimeException failure) {
                runOnUiThread(()->{if(request==token&&!isDestroyed()) {message("Couldn’t open the image.");library();}});
            }
        });
    }

    // Immutable snapshot. A new choice can invalidate work without changing
    // the bitmap or parameters already being used by the worker.
    private final class Design {
        final Collection.Art art=selected<0?null:choices.get(selected);
        final Bitmap photo=source;
        final int kind=selected==CREATE?subject:-1, key=seed, mode=effect, amount=strength;
        final int[] colors=Studio.PALETTES[style];
        final float x=focusX,y=focusY;
        final Rect size=screen();
        Bitmap bitmap(boolean full) throws IOException {return bitmap(full,mode);}
        Bitmap bitmap(boolean full,int useEffect) throws IOException {
            int max=Math.max(size.width(),size.height());
            float scale=full?1:Math.min(1,1350f/max);
            int w=Math.max(1,Math.round(size.width()*scale)),h=Math.max(1,Math.round(size.height()*scale));
            Bitmap result=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            if(kind<0) {
                if(art!=null && art.solid()) result.eraseColor(art.color);
                else {
                    Bitmap raw=art==null?photo:art.load(Picker.this,full?max:1350);
                    if(raw==null) throw new IOException("Missing source");
                    Canvas canvas=new Canvas(result);
                    canvas.drawColor(Color.BLACK);
                    float fit=Math.max((float)w/raw.getWidth(),(float)h/raw.getHeight());
                    float a=raw.getWidth()*fit/2,b=raw.getHeight()*fit/2;
                    canvas.drawBitmap(raw,null,new RectF(w*.5f-a,h*.5f-b,w*.5f+a,h*.5f+b),
                            new Paint(Paint.FILTER_BITMAP_FLAG));
                    if(art!=null)raw.recycle();
                }
            }
            if((kind>=0||useEffect!=0)&&!Studio.render(result,kind,key,colors,useEffect,amount,x,y))
                throw new IOException("Rendering failed");
            return result;
        }
    }
    private String description() {
        if(effect==3)return "Depth   ·   Tap the preview to focus";
        if(selected==CUSTOM)return "My image";
        if(selected==CREATE)return subject==3?"Geometric design":"AI contours   ·   Generated on device";
        Collection.Art a=choices.get(selected);
        return a.group+"   /   "+a.title;
    }
    private void render() {
        root.removeCallbacks(updateEffect);
        if(selected==CUSTOM && source==null)return;
        int request=++token;
        Design design=new Design();
        if(pending!=null)pending.cancel(false);
        info.setText(description()); image.setContentDescription(description());
        apply.setEnabled(false);
        pending=worker.submit(()->{
            try {
                Bitmap b=design.bitmap(false);
                runOnUiThread(()->{
                    if(request!=token || isDestroyed()) {b.recycle();return;}
                    preview=b;image.setImageBitmap(b);
                    apply.setEnabled(!APPLYING.get());
                });
            } catch(IOException|RuntimeException failure) {
                runOnUiThread(()->{if(request==token&&!isDestroyed())info.setText("Couldn’t load preview");});
            }
        });
    }

    private void choose() {
        if(preview==null)return;
        WallpaperManager wm=getSystemService(WallpaperManager.class);
        if(!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed()) {
            message("Wallpaper changes are unavailable on this device.");return;
        }
        boolean motion=getPackageManager().hasSystemFeature("android.software.live_wallpaper")
                && (selected<0 || !choices.get(selected).solid());
        String[] items=motion?new String[]{"Home screen","Lock screen","Both screens","Live wallpaper…"}
                :new String[]{"Home screen","Lock screen","Both screens"};
        Design design=new Design();
        new AlertDialog.Builder(this).setTitle("Set wallpaper on").setItems(items,(d,i)->{
            if(!APPLYING.compareAndSet(false,true))return;
            apply.setEnabled(false);
            worker.execute(()->{
                String result=null;
                try {
                    if(i==3) {
                        Bitmap bitmap=design.bitmap(true);
                        Bitmap sharp=null;
                        try {
                            if(design.mode==1)sharp=design.bitmap(true,0);
                            Drift.stage(Picker.this,bitmap,design.mode,design.x,design.y,sharp);
                        } finally {
                            bitmap.recycle();
                            if(sharp!=null)sharp.recycle();
                        }
                    } else {
                        int flags=i==0?WallpaperManager.FLAG_SYSTEM:i==1?WallpaperManager.FLAG_LOCK:
                                WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK;
                        int id;
                        if(design.mode==0 && design.art!=null && !design.art.solid()) {
                            try(InputStream in=design.art.open(Picker.this)) {
                                id=wm.setStream(in,null,false,flags);
                            }
                        } else {
                            Bitmap b=design.bitmap(true);
                            try {id=wm.setBitmap(b,null,false,flags);}
                            finally {b.recycle();}
                        }
                        result=id>0?"Wallpaper applied":"Wallpaper change declined";
                    }
                } catch(IOException|RuntimeException failure) {result="Couldn’t set wallpaper. Try the system picker.";}
                finally {APPLYING.set(false);}
                String status=result;
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    if(apply!=null && preview!=null && pending.isDone())apply.setEnabled(true);
                    if(status!=null) message(status); else previewLive();
                });
            });
        }).setNegativeButton("Cancel",null).show();
    }
    private void previewLive() {
        try {
            startActivityForResult(new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,Drift.class)),LIVE);
        } catch(ActivityNotFoundException|SecurityException unavailable) {
            Drift.finishPreview(this,false);
            message("The system live wallpaper picker is unavailable.");
        }
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putBoolean("editing",editing); b.putInt("selection",selected);
        b.putInt("group",group); b.putInt("scroll",editing?scroll:gallery.getFirstVisiblePosition());
        b.putParcelable("uri",custom);b.putInt("seed",seed); b.putInt("subject",subject); b.putInt("style",style);
        b.putInt("effect",effect); b.putInt("strength",strength); b.putFloat("x",focusX); b.putFloat("y",focusY);
    }
    @Override protected void onDestroy() {
        ++token;
        if(root!=null) root.removeCallbacks(updateEffect);
        if(pending!=null)pending.cancel(false);
        loader.shutdownNow(); worker.shutdown(); super.onDestroy();
    }
}
