// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.app.*;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.TextUtils;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

public final class Picker extends Activity {
    private static final int[] FILES = {R.raw.azuron,R.raw.embrin,R.raw.emyl_dark,R.raw.emyl_light};
    private static final String[] NAMES = {"Azuron","Embrin","Emyl Dark","Emyl Light"};
    private static final AtomicBoolean APPLYING = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> pending;
    private ImageView image;
    private TextView name, count;
    private Button apply;
    private static final String PICK_DOWNLOADS="local.port.dotwalls.PICK_DOWNLOADS";
    private static final int PICK_IMAGE=1;
    private Uri custom;
    private Bitmap photo;
    private int selected, request;

    private int dp(int v) {return Math.round(v*getResources().getDisplayMetrics().density);}
    private LinearLayout.LayoutParams lp(int w,int h,float weight) {
        return new LinearLayout.LayoutParams(w,h,weight);
    }
    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }
    private TextView title(int size) {
        TextView t = new TextView(this);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        return t;
    }
    private Button button(String text,int bg,int fg) {
        Button b = new Button(this);
        b.setText(text); b.setTextSize(16); b.setAllCaps(false); b.setTextColor(fg);
        b.setPadding(0,0,0,0); b.setMinWidth(0);
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(32)); d.setColor(bg);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x50808080),d,null));
        return b;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout base = row();
        base.setOrientation(LinearLayout.VERTICAL);
        base.setOnApplyWindowInsetsListener((v,w)->{
            Insets i=w.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(dp(18)+i.left,dp(8)+i.top,dp(14)+i.right,dp(15)+i.bottom);
            return w;
        });
        LinearLayout top = row();
        TextView title = title(22);
        title.setText("WALLPAPERS");
        title.setTypeface(getResources().getFont(R.font.dots));
        top.addView(title, lp(0,-2,1));
        Button close = button("×",0xff323232,-1);
        close.setContentDescription("Close"); close.setTextSize(24);
        close.setOnClickListener(v->finish());
        top.addView(close, lp(dp(48),dp(48),0));
        base.addView(top,lp(-1,dp(56),0));
        image = new ImageView(this); image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setPadding(0,dp(12),0,dp(10));
        GestureDetector gd = new GestureDetector(this,new GestureDetector.SimpleOnGestureListener(){
            @Override public boolean onDown(MotionEvent e){return true;}
            @Override public boolean onFling(MotionEvent a,MotionEvent b,float vx,float vy) {
                if(a==null || Math.abs(vx)<=Math.abs(vy) || Math.abs(b.getX()-a.getX())<dp(34))return false;
                show(selected+(vx<0?1:-1)); return true;
            }
        });
        image.setOnTouchListener((v,e)->gd.onTouchEvent(e));
        base.addView(image,lp(-1,0,1));
        LinearLayout caption=row();
        name=title(21);name.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        count=title(16);count.setTextColor(0xffbdbdbd);
        caption.addView(name,lp(0,-2,1)); caption.addView(count,lp(-2,-2,0));
        base.addView(caption,lp(-1,dp(46),0));
        LinearLayout controls=row();
        Button prev=button("‹",0xff303030,-1),next=button("›",0xff303030,-1);
        prev.setTextSize(32); next.setTextSize(32);
        prev.setContentDescription("Previous wallpaper");next.setContentDescription("Next wallpaper");
        prev.setOnClickListener(v->show(selected-1)); next.setOnClickListener(v->show(selected+1));
        controls.addView(prev,lp(dp(54),dp(54),0));
        apply=button("Set wallpaper",0xfffafafa,0xff111111);
        apply.setOnClickListener(v->choose());
        LinearLayout.LayoutParams fill=lp(0,dp(54),1);
        fill.setMargins(dp(12),0,dp(12),0);
        controls.addView(apply,fill);controls.addView(next,lp(dp(54),dp(54),0));
        base.addView(controls,lp(-1,dp(60),0));
        Button browse=button("Choose from Downloads",0xff303030,Color.WHITE);
        browse.setOnClickListener(v->openDownloads());
        LinearLayout.LayoutParams bottom=lp(-1,dp(50),0);
        bottom.topMargin=dp(8);
        base.addView(browse,bottom);
        setContentView(base);
        if (state!=null) {
            custom=state.getParcelable("image");
            show(state.getInt("selected"));
            return;
        }
        Intent intent=getIntent();
        String action=intent.getAction();
        if (Intent.ACTION_SEND.equals(action) || Intent.ACTION_ATTACH_DATA.equals(action)) {
            Object stream=intent.getParcelableExtra(Intent.EXTRA_STREAM);
            importImage(stream instanceof Uri ? (Uri)stream : intent.getData());
        } else {
            show(0);
            if (PICK_DOWNLOADS.equals(action)) openDownloads();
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
        if (code==PICK_IMAGE && result==RESULT_OK && data!=null) importImage(data.getData());
    }

    private void importImage(Uri uri) {
        if (uri==null || !"content".equals(uri.getScheme())) {
            Toast.makeText(this,"Choose an image from the file picker.",Toast.LENGTH_SHORT).show();
            if (name.length()==0) show(0);
            return;
        }
        custom=uri;
        show(FILES.length);
    }

    private String displayName(Uri uri) {
        try (Cursor c=getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},
                null,null,null)) {
            if (c!=null && c.moveToFirst() && c.getColumnCount()>0) {
                String label=c.getString(0);
                if (label!=null && !label.trim().isEmpty()) return label;
            }
        } catch (RuntimeException ignored) { /* A provider can omit metadata. */ }
        return "My wallpaper";
    }

    private Bitmap decodePhoto(Uri uri,Rect screen) throws IOException {
        // Decode orientation and crop once off the UI thread. The same pixels
        // feed preview and setBitmap, even for a one-shot shared URI.
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),
                (decoder,info,source)->{
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                    float cover=Math.max((float)screen.width()/w,(float)screen.height()/h);
                    float scale=Math.min(Math.min(1f,cover),4096f/Math.max(w,h));
                    int width=Math.max(1,Math.round(w*scale)), height=Math.max(1,Math.round(h*scale));
                    decoder.setTargetSize(width,height);
                    double fit=Math.min((double)width/screen.width(),(double)height/screen.height());
                    int cw=Math.max(1,(int)Math.round(screen.width()*fit));
                    int ch=Math.max(1,(int)Math.round(screen.height()*fit));
                    int x=(width-cw)/2, y=(height-ch)/2;
                    decoder.setCrop(new Rect(x,y,x+cw,y+ch));
                });
    }

    private void show(int index) {
        final int token=++request;
        int total=FILES.length+(custom!=null?1:0);
        final int position=selected=Math.floorMod(index,total);
        final Uri uri=position==FILES.length?custom:null;
        final Rect screen=getWindowManager().getMaximumWindowMetrics().getBounds();
        name.setText(uri==null?NAMES[position]:"Loading image…");
        count.setText((position+1)+" / "+total);
        image.setContentDescription(name.getText());
        image.setImageDrawable(null);
        photo=null;
        apply.setEnabled(false);
        if(pending!=null) pending.cancel(false);
        pending=worker.submit(()->{
            Bitmap decoded;
            String title;
            try {
                if (uri!=null) {
                    decoded=decodePhoto(uri,screen);
                    title=displayName(uri);
                } else {
                    BitmapFactory.Options o=new BitmapFactory.Options();
                    o.inScaled=false; o.inSampleSize=2;
                    decoded=BitmapFactory.decodeResource(getResources(),FILES[position],o);
                    title=NAMES[position];
                }
                if (decoded==null) throw new IOException("No image");
            } catch (IOException | RuntimeException failure) {
                runOnUiThread(()->{
                    if (token!=request || isDestroyed()) return;
                    Toast.makeText(this,"Couldn’t open this image. Choose another file.",
                            Toast.LENGTH_LONG).show();
                    if (uri!=null) { custom=null; show(0); }
                });
                return;
            }
            runOnUiThread(()->{
                if (token!=request || isDestroyed()) return;
                if (uri!=null) photo=decoded;
                name.setText(title);
                image.setContentDescription(title);
                image.setImageBitmap(decoded);
                apply.setEnabled(true);
            });
        });
    }

    private void choose() {
        int index=selected;
        Bitmap chosen=photo;
        if (index==FILES.length && chosen==null) return;
        new AlertDialog.Builder(this).setTitle("Set wallpaper on")
            .setItems(new String[]{"Home screen","Lock screen","Both screens"},(dialog,pos)->{
                int flags=pos==0 ? WallpaperManager.FLAG_SYSTEM : pos==1 ? WallpaperManager.FLAG_LOCK :
                    WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK;
                set(index,chosen,flags);
            }).setNegativeButton("Cancel",null).show();
    }

    private void set(int index,Bitmap chosen,int flags) {
        WallpaperManager wm=getSystemService(WallpaperManager.class);
        if(!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed()){
            Toast.makeText(this,"Wallpaper changes are unavailable on this device",Toast.LENGTH_LONG).show();return;
        }
        if(!APPLYING.compareAndSet(false,true))return;
        apply.setText("Applying…");
        worker.execute(()->{
            String result;
            try {
                int id;
                if (chosen!=null) {
                    id=wm.setBitmap(chosen,null,false,flags);
                } else {
                    try(InputStream source=getResources().openRawResource(FILES[index])){
                        id=wm.setStream(source,null,false,flags);
                    }
                }
                result=id>0?"Wallpaper applied":"Wallpaper change declined";
            }catch(IOException | RuntimeException ex){
                result="Could not set wallpaper. Try the system picker.";
            }finally{APPLYING.set(false);}
            String msg=result;
            runOnUiThread(()->{
                Toast.makeText(getApplicationContext(),msg,Toast.LENGTH_SHORT).show();
                if(!isDestroyed())apply.setText("Set wallpaper");
            });
        });
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("selected",selected);
        b.putParcelable("image",custom);
    }
    @Override protected void onDestroy() {++request; worker.shutdown();super.onDestroy();}
}
