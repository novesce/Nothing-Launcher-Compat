// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwalls;

import android.app.KeyguardManager;
import android.content.*;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.*;
import android.service.wallpaper.WallpaperService;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import java.io.*;
import java.util.concurrent.*;

/** A staged system preview is separate from the current live wallpaper. */
public final class Drift extends WallpaperService {
    private static final String TEMP="motion.tmp", NEXT="motion.preview", ACTIVE="motion.active";
    private final ExecutorService decoder=Executors.newSingleThreadExecutor();

    static void stage(Context c,Bitmap image,int mode,float x,float y,Bitmap sharp) throws IOException {
        try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(c.openFileOutput(TEMP,MODE_PRIVATE)))) {
            out.writeInt(mode); out.writeFloat(x); out.writeFloat(y);
            if(!image.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException();
        }
        if(sharp!=null) {
            try(OutputStream out=c.openFileOutput(TEMP+".clear",MODE_PRIVATE)) {
                if(!sharp.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException();
            }
            if(!c.getFileStreamPath(TEMP+".clear").renameTo(c.getFileStreamPath(NEXT+".clear")))
                throw new IOException();
        } else c.deleteFile(NEXT+".clear");
        if(!c.getFileStreamPath(TEMP).renameTo(c.getFileStreamPath(NEXT)))throw new IOException();
    }
    static void finishPreview(Context c,boolean accept) {
        if(accept && c.getFileStreamPath(NEXT).renameTo(c.getFileStreamPath(ACTIVE))) {
            if(!c.getFileStreamPath(NEXT+".clear").renameTo(c.getFileStreamPath(ACTIVE+".clear")))
                c.deleteFile(ACTIVE+".clear");
            c.getSharedPreferences("motion",MODE_PRIVATE).edit().putLong("version",System.nanoTime()).apply();
        } else {
            c.deleteFile(NEXT);c.deleteFile(NEXT+".clear");
        }
    }

    @Override public Engine onCreateEngine() {return new Motion();}
    @Override public void onDestroy() {decoder.shutdownNow();super.onDestroy();}

    private final class Motion extends Engine implements SharedPreferences.OnSharedPreferenceChangeListener {
        private final Handler handler=new Handler(Looper.getMainLooper());
        private final SharedPreferences prefs=getSharedPreferences("motion",MODE_PRIVATE);
        private final Runnable tick=()->draw(false);
        private final Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
        private final RectF region=new RectF();
        private static final int NX=20, NY=36;
        private final float[] mesh=new float[2*(NX+1)*(NY+1)];
        private Bitmap image,clear;
        private boolean showing,surface,dead,locked;
        private final BroadcastReceiver unlock=new BroadcastReceiver() {
            @Override public void onReceive(Context c,Intent intent) {
                locked=false;
                if(showing && clear!=null) {
                    start=SystemClock.uptimeMillis();
                    schedule();
                }
            }
        };
        private int revision,mode;
        private float focusX,focusY,page,drag,pan;
        private long start;

        @Override public void onCreate(SurfaceHolder holder) {
            super.onCreate(holder);
            registerReceiver(unlock,new IntentFilter(Intent.ACTION_USER_PRESENT));
            setTouchEventsEnabled(true);
            setOffsetNotificationsEnabled(true);
            prefs.registerOnSharedPreferenceChangeListener(this);
            load();
        }
        @Override public void onSharedPreferenceChanged(SharedPreferences p,String key) {
            if(!isPreview())load();
        }
        private void load() {
            int id=++revision;
            String file=isPreview() && getFileStreamPath(NEXT).isFile()?NEXT:ACTIVE;
            decoder.execute(()->{
                Bitmap result=null,sharp=null;
                int effect=0; float x=.5f,y=.5f;
                try(DataInputStream in=new DataInputStream(new BufferedInputStream(openFileInput(file)))) {
                    effect=in.readInt(); x=in.readFloat(); y=in.readFloat();
                    result=BitmapFactory.decodeStream(in);
                    if(effect==1)sharp=BitmapFactory.decodeFile(getFileStreamPath(file+".clear").getPath());
                } catch(IOException ignored) { /* System picker first launch uses the bundled image. */ }
                if(result==null)result=BitmapFactory.decodeResource(getResources(),R.raw.azuron);
                final Bitmap bitmap=result,original=sharp;
                final int style=effect;
                final float fx=x,fy=y;
                handler.post(()->{
                    if(dead||revision!=id)return;
                    image=bitmap; clear=original; mode=style; focusX=fx; focusY=fy;
                    start=SystemClock.uptimeMillis();draw(true);
                });
            });
        }
        @Override public void onVisibilityChanged(boolean visible) {
            showing=visible;
            handler.removeCallbacks(tick);
            if(visible) {
                locked=getSystemService(KeyguardManager.class).isKeyguardLocked();
                start=SystemClock.uptimeMillis();
                draw(true);
            }
        }
        @Override public void onSurfaceChanged(SurfaceHolder h,int format,int w,int height) {
            super.onSurfaceChanged(h,format,w,height); surface=true;draw(true);
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder h) {draw(true);}
        @Override public void onSurfaceDestroyed(SurfaceHolder h) {
            surface=false; handler.removeCallbacks(tick);super.onSurfaceDestroyed(h);
        }
        @Override public void onOffsetsChanged(float x,float y,float xs,float ys,int xp,int yp) {
            page=x-.5f; schedule();
        }
        @Override public void onTouchEvent(MotionEvent e) {
            int action=e.getActionMasked();
            drag=(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)?0:
                    e.getX()/Math.max(1,getSurfaceHolder().getSurfaceFrame().width())-.5f;
            schedule();
        }
        private void schedule() {
            if(showing && surface && !handler.hasCallbacks(tick))handler.postDelayed(tick,40);
        }
        private void draw(boolean force) {
            if(dead || !surface || image==null || (!showing&&!force))return;
            SurfaceHolder holder=getSurfaceHolder();
            if(!holder.getSurface().isValid())return;
            Canvas c;
            try { c=holder.lockHardwareCanvas(); }
            catch(IllegalStateException | IllegalArgumentException unavailable) {return;}
            if(c==null)return;
            try {
                float w=c.getWidth(),h=c.getHeight();
                float cover=Math.max(w/image.getWidth(),h/image.getHeight())*1.12f;
                float t=(SystemClock.uptimeMillis()-start)*.001f;
                float goal=page+drag;
                pan+=(goal-pan)*.19f;
                // Ease to rest after showing Home. No idle rendering until an input or unlock.
                float wave=t<7?(float)Math.sin(t*1.7952)*(1-t/7):0;
                float left=(w-image.getWidth()*cover)/2+w*(.03f*wave-.035f*pan);
                float top=(h-image.getHeight()*cover)/2+h*.012f*wave;
                region.set(left,top,left+image.getWidth()*cover,top+image.getHeight()*cover);
                if(mode==3) {
                    int n=0;
                    for(int j=0;j<=NY;j++)for(int i=0;i<=NX;i++) {
                        float u=(float)i/NX,v=(float)j/NY;
                        float dx=u-focusX,dy=(v-focusY)*1.55f;
                        float depth=Math.max(0,1-6*(dx*dx+dy*dy));
                        mesh[n++]=left+region.width()*u+w*depth*depth*(pan-wave)*.025f;
                        mesh[n++]=top+region.height()*v-h*depth*depth*wave*.01f;
                    }
                    c.drawBitmapMesh(image,NX,NY,mesh,0,null,0,paint);
                } else {
                    c.drawBitmap(image,null,region,paint);
                    if(clear!=null && mode==1) {
                        paint.setAlpha(locked?255:Math.max(0,Math.round(255-200*t)));
                        if(paint.getAlpha()>0)c.drawBitmap(clear,null,region,paint);
                        paint.setAlpha(255);
                    }
                }
                if(t<7||Math.abs(pan-goal)>.0005f)schedule();
            } finally {holder.unlockCanvasAndPost(c);}
        }
        @Override public void onDestroy() {
            dead=true;handler.removeCallbacks(tick);
            unregisterReceiver(unlock);
            prefs.unregisterOnSharedPreferenceChangeListener(this);
            image=clear=null; super.onDestroy();
        }
    }
}
