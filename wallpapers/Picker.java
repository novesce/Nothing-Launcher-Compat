// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.app.*;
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
        setContentView(base);
        show(state==null?0:state.getInt("selected"));
    }
    private void show(int index) {
        final int token=++request;
        selected=Math.floorMod(index,FILES.length);
        int file=FILES[selected];
        name.setText(NAMES[selected]);count.setText((selected+1)+" / "+FILES.length);
        image.setContentDescription(NAMES[selected]); image.setImageDrawable(null);
        apply.setEnabled(false);
        if(pending!=null)pending.cancel(false);
        pending=worker.submit(()->{
            BitmapFactory.Options o=new BitmapFactory.Options();
            o.inScaled=false; o.inSampleSize=2;
            Bitmap b=BitmapFactory.decodeResource(getResources(),file,o);
            runOnUiThread(()->{
                if(token!=request||isDestroyed())return;
                image.setImageBitmap(b);apply.setEnabled(b!=null);
            });
        });
    }
    private void choose() {
        int index=selected;
        new AlertDialog.Builder(this).setTitle("Apply "+NAMES[index]+" to")
            .setItems(new String[]{"Home screen","Lock screen","Both screens"},(dialog,pos)->{
                int flags=pos==0 ? WallpaperManager.FLAG_SYSTEM : pos==1 ? WallpaperManager.FLAG_LOCK :
                    WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK;
                set(index,flags);
            }).setNegativeButton("Cancel",null).show();
    }
    private void set(int index,int flags) {
        WallpaperManager wm=getSystemService(WallpaperManager.class);
        if(!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed()){
            Toast.makeText(this,"Wallpaper changes are unavailable on this device",Toast.LENGTH_LONG).show();return;
        }
        if(!APPLYING.compareAndSet(false,true))return;
        apply.setText("Applying…");
        worker.execute(()->{
            String result;
            try(InputStream source=getResources().openRawResource(FILES[index])){
                int id=wm.setStream(source,null,false,flags);
                result=id>0?NAMES[index]+" applied":"Wallpaper change declined";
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
    @Override protected void onSaveInstanceState(Bundle b) {super.onSaveInstanceState(b);b.putInt("selected",selected);}
    @Override protected void onDestroy() {++request; worker.shutdown();super.onDestroy();}
}
