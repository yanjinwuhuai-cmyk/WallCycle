package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.service.wallpaper.WallpaperService;
import android.view.SurfaceHolder;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static app.shijing.wall.Library.*;
import static app.shijing.wall.Shuffle.*;

// One shared selection across every live surface. Visibility, unlock, previews and redraws
// never advance the sequence. Only a sleep edge or an explicit user action does that.
public class Live extends WallpaperService {
    private static volatile Live instance,desk;
    boolean homeOnly(){return false;}
    private boolean real(){return homeOnly()?desk==this:instance==this;}
    private boolean matchesMode(){return desktop(this)==homeOnly();}
    private long appliedToken;
    private boolean blocked;
    static boolean desktopActive(){Live d=desk;return d!=null&&desktop(d);}
    static boolean desktopBlocked(){Live d=desk;return d!=null&&d.blocked;}
    static boolean deskReady(){
        Live d=desk;
        return d!=null&&!d.blocked&&!d.queued.isEmpty()&&d.frames.containsKey(d.queued);
    }
    private static final ExecutorService DECODER=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Set<Panel> panels=new HashSet<>();
    private final Map<String,Bitmap> frames=new HashMap<>();
    private final Map<String,WallpaperColors> palettes=new HashMap<>();
    private final Set<String> decoding=new HashSet<>();
    private ScreenMonitor monitor;
    private boolean closed;
    private String current="",queued="";
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{
        if("desktop".equals(k)||"items".equals(k)||"enabled".equals(k)||("last"+(homeOnly()?HOME:LOCK)).equals(k))refresh();
    };
    static boolean active(){Live l=instance;return l!=null&&!desktop(l);}
    static String frame(){Live l=instance;return l==null?"":l.current;}
    static boolean installed(Context c){
        boolean home=desktop(c);
        if(home?desktopActive():active())return true;
        try{
            WallpaperManager wm=WallpaperManager.getInstance(c);
            WallpaperInfo info=wm.getWallpaperInfo();
            if(info!=null && new ComponentName(c,home?DesktopLive.class:Live.class).equals(info.getComponent()))return true;
        }catch(RuntimeException ignored){}
        return false;
    }
    @Override public void onCreate(){
        super.onCreate();
        prefs(this).registerOnSharedPreferenceChangeListener(listener);
    }
    @Override public Engine onCreateEngine(){return new Panel();}
    private void attached(){
        if(closed)return;
        boolean serving=false,allowed=false;
        for(Panel p:panels)if(!p.isPreview()&&p.servesHome()){
            serving=true;
            if(p.safe())allowed=true;
        }
        blocked=homeOnly()&&serving&&!allowed;
        if(serving && !real()){
            if(homeOnly())desk=this;else instance=this;
            if(matchesMode()){
                stopService(new Intent(this,RotationService.class));
                prefs(this).edit().putLong("startedAt",System.currentTimeMillis()).apply();
            }
        }else if(!serving && real()){
            if(homeOnly())desk=null;else instance=null;
        }
        if(homeOnly()&&serving){
            SharedPreferences.Editor e=prefs(this).edit().putBoolean("deskBlocked",blocked);
            if(blocked)e.putString("error","系统合并了桌面和锁屏，点此设置固定锁屏");
            else if(prefs(this).getString("error","").startsWith("系统合并了"))e.remove("error");
            e.apply();
        }
        refresh();
    }
    private void refresh(){
        if(closed)return;
        boolean watching=real()&&matchesMode()&&enabled(this)&&!blocked;
        if(watching && monitor==null){
            appliedToken=0;
            monitor=new ScreenMonitor(this,this::sleep,homeOnly()?this::wake:null);
        }
        if(!watching && monitor!=null){monitor.close();monitor=null;}
        Map<String,Integer> all=all(this);
        List<String> pool=eligible(all,homeOnly());
        String prior=last(this,homeOnly()?HOME:LOCK);
        String id=pool.contains(prior)?prior:pool.isEmpty()?"":pool.get(pool.size()-1);
        if(homeOnly() && !desktop(this))id="";
        if(!homeOnly() && desktop(this)){
            // Never bind a desktop-only photo to the frozen lock wallpaper.
            String pin=prefs(this).getString("frozenLock","");
            if(!pin.isEmpty()&&(frames.containsKey(pin)||file(this,pin).isFile()))id=pin;
            else if(!current.isEmpty()&&frames.containsKey(current))id=current;
            else id="";
        }
        boolean moved=!current.equals(id);
        current=id;
        if(!watching||pool.size()<2)queued="";
        else if(moved||!pool.contains(queued)||current.equals(queued))queued=homeOnly()?desktopNext(all,current,RANDOM):next(all,current,current,RANDOM);
        if(homeOnly()&&queued.isEmpty()&&real()&&prefs(this).getBoolean("deskReady",false))prefs(this).edit().putBoolean("deskReady",false).apply();
        frames.keySet().removeIf(k->!k.equals(current)&&!k.equals(queued));
        palettes.keySet().retainAll(frames.keySet());
        prepare(current);prepare(queued);
        if(moved && palettes.containsKey(current))publishPalette();
        if(moved && (monitor==null||monitor.power.isInteractive()))render();
        if(moved && monitor!=null && !monitor.power.isInteractive()){
            for(Panel p:panels)if(!p.isPreview()&&!p.isVisible())p.paintFrame();
        }
    }
    private void prepare(String key){
        if(key.isEmpty()||frames.containsKey(key)||!decoding.add(key))return;
        DECODER.execute(()->{
            Bitmap decoded=null;
            try{decoded=image(this,key,1440);}catch(Exception|OutOfMemoryError ignored){}
            final Bitmap frame=decoded;
            final WallpaperColors colors=extract(frame);
            main.post(()->{
                decoding.remove(key);
                if(closed||(!current.equals(key)&&!queued.equals(key)))return;
                if(frame==null){
                    prefs(this).edit().putString("error","无法加载壁纸，请检查同步照片").apply();
                    return;
                }
                frames.put(key,frame);
                if(colors!=null)palettes.put(key,colors);
                if(homeOnly()&&real()&&queued.equals(key))prefs(this).edit().putBoolean("deskReady",true).putLong("preparedAt",System.currentTimeMillis()).apply();
                if(current.equals(key)){render();publishPalette();}
            });
        });
    }
    private WallpaperColors extract(Bitmap source){
        if(source==null)return null;
        try{return WallpaperColors.fromBitmap(source);}catch(RuntimeException|OutOfMemoryError ignored){return null;}
    }
    private void publishPalette(){
        for(Panel panel:panels)if(!panel.isPreview())panel.publish();
    }
    private void wake(long token){
        if(!homeOnly()||!matchesMode()||!enabled(this)||!real()||blocked)return;
        prefs(this).edit().putLong("wakeAt",System.currentTimeMillis()).apply();
        if(appliedToken==token)return;
        // Late notifications must not swap the image once the desktop is in view.
        for(Panel p:panels)if(!p.isPreview()&&p.isVisible()&&!getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        advanceDesktop(token,true);
    }
    private void advanceDesktop(long token,boolean wake){
        if(monitor==null||!monitor.valid(token)||!enabled(this)||!matchesMode()||!real()||blocked||token==appliedToken)return;
        String id=queued;
        if(id.isEmpty()||id.equals(current)||!frames.containsKey(id)||(all(this).getOrDefault(id,0)&HOME)==0){
            refresh();return;
        }
        appliedToken=token;
        android.util.Log.i("Shijing","Decoded desktop swap token="+token+" wake="+wake);
        recordDesktop(this,id,wake?"动态桌面 · 亮屏前补换":"动态桌面 · 熄屏已换图");
        refresh();
    }
    private void sleep(long token){
        if(!matchesMode())return;
        if(homeOnly()){
            prefs(this).edit().putLong("sleepAt",System.currentTimeMillis()).apply();
            advanceDesktop(token,false);return;
        }
        if(monitor==null||!monitor.valid(token)||!enabled(this))return;
        prefs(this).edit().putLong("sleepAt",System.currentTimeMillis()).apply();
        String id=queued;
        if(id.isEmpty()||id.equals(current)||all(this).getOrDefault(id,0)!=BOTH){refresh();return;}
        android.util.Log.i("Shijing","Switched live frame at sleep");
        record(this,id,"动态壁纸 · "+(frames.containsKey(id)?"已切换预加载图片":"已选定下一张"));
        refresh();
    }
    private void render(){
        for(Panel panel:panels)if(panel.isVisible())panel.paintFrame();
    }
    @Override public void onDestroy(){
        closed=true;
        if(monitor!=null){monitor.close();monitor=null;}
        if(instance==this)instance=null;
        if(desk==this)desk=null;
        prefs(this).unregisterOnSharedPreferenceChangeListener(listener);
        frames.clear();palettes.clear();
        super.onDestroy();
    }
    private final class Panel extends Engine {
        boolean ready;
        boolean servesHome(){
            if(Build.VERSION.SDK_INT<34)return true;
            int flags=getWallpaperFlags();
            return flags==0||(flags&WallpaperManager.FLAG_SYSTEM)!=0;
        }
        boolean safe(){
            return !homeOnly()||isPreview()||(Build.VERSION.SDK_INT>=34 && getWallpaperFlags()==WallpaperManager.FLAG_SYSTEM);
        }
        @Override public void onWallpaperFlagsChanged(int flags){
            if(panels.contains(this)){attached();paintFrame();}
        }
        @Override public WallpaperColors onComputeColors(){return safe()?palettes.get(current):null;}
        private String published="";
        void publish(){
            if(ready&&safe()&&!current.equals(published)&&palettes.containsKey(current)){
                try{notifyColorsChanged();published=current;}catch(RuntimeException ignored){}
            }
        }
        @Override public void onCreate(SurfaceHolder holder){
            super.onCreate(holder);setTouchEventsEnabled(false);setOffsetNotificationsEnabled(false);
            panels.add(this);attached();
        }
        @Override public void onSurfaceChanged(SurfaceHolder h,int fmt,int w,int height){
            super.onSurfaceChanged(h,fmt,w,height);ready=true;paintFrame();if(!isPreview())publish();
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder h){paintFrame();}
        @Override public Bundle onCommand(String action,int x,int y,int z,Bundle extras,boolean resultRequested){
            if(!isPreview()&&monitor!=null&&"android.wallpaper.goingtosleep".equals(action)){
                android.util.Log.i("Shijing","Sleep signal from system wallpaper host");
                monitor.sleepHint();
            }
            return super.onCommand(action,x,y,z,extras,resultRequested);
        }
        @Override public void onVisibilityChanged(boolean visible){
            if(visible){paintFrame();return;}
            if(!isPreview() && monitor!=null && !monitor.power.isInteractive()){
                monitor.sleepHint();
                paintFrame();
            }
        }
        @Override public void onSurfaceDestroyed(SurfaceHolder h){ready=false;super.onSurfaceDestroyed(h);}
        @Override public void onDestroy(){
            ready=false;panels.remove(this);attached();super.onDestroy();
        }
        void paintFrame(){
            if(!ready||closed)return;
            boolean allowed=safe();
            Bitmap bmp=allowed?frames.get(current):null;
            if(allowed&&bmp==null&&!current.isEmpty())return;
            SurfaceHolder h=getSurfaceHolder();
            Canvas c=null;
            try{
                c=h.lockCanvas();
                if(c==null)return;
                c.drawColor(0xff133e42);
                if(bmp!=null){
                    int sw=c.getWidth(),sh=c.getHeight();
                    float scale=Math.max((float)sw/bmp.getWidth(),(float)sh/bmp.getHeight());
                    float dx=(sw-bmp.getWidth()*scale)/2f,dy=(sh-bmp.getHeight()*scale)/2f;
                    c.drawBitmap(bmp,null,new RectF(dx,dy,sw-dx,sh-dy),new Paint(Paint.FILTER_BITMAP_FLAG));
                }else if(!allowed||current.isEmpty()){
                    Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);
                    text.setColor(Color.WHITE);text.setTextAlign(Paint.Align.CENTER);
                    text.setTextSize(16*getResources().getDisplayMetrics().scaledDensity);
                    c.drawText(!allowed?"请在拾景中选择固定锁屏":homeOnly()?"请在拾景中选择「仅桌面」并添加照片":"请在拾景中添加同步照片",c.getWidth()/2f,c.getHeight()/2f,text);
                }
            }catch(RuntimeException ignored){}
            finally{if(c!=null)try{h.unlockCanvasAndPost(c);}catch(RuntimeException ignored){}}
        }
    }
}
