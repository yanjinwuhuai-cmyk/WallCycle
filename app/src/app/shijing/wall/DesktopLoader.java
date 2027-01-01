package app.shijing.wall;

import android.app.WallpaperManager;
import android.content.*;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import static app.shijing.wall.Library.*;
import static app.shijing.wall.Shuffle.*;

// Runs on Library.WALL. Import already performed the crop, orientation and JPEG
// encoding. Preload the exact encoded payload that WallpaperManager needs.
final class DesktopLoader {
    private static final int MAX_BYTES=16*1024*1024;
    private static final String TAG="Shijing";
    private static volatile DesktopLoader owner;
    private final Context ctx;
    private final WallpaperManager wm;
    private final SharedPreferences sp;
    private volatile boolean closed;
    private volatile Frame ready;
    private Attempt attempt;
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{
        if("items".equals(k)||("last"+HOME).equals(k)||"enabled".equals(k)||"desktop".equals(k))
            WALL.execute(this::prepare);
    };
    private static final class Frame {
        final String key,prior,items;
        final byte[] jpeg;
        Frame(String k,String last,String snapshot,byte[] data){
            key=k;prior=last;items=snapshot;jpeg=data;
        }
    }
    private static final class Attempt {
        long token;
        Frame frame;
        boolean done,checked;
        int before;
    }
    DesktopLoader(Context c){
        ctx=c.getApplicationContext();
        wm=WallpaperManager.getInstance(ctx);
        sp=prefs(ctx);
        owner=this;
        sp.registerOnSharedPreferenceChangeListener(listener);
        WALL.execute(this::prepare);
    }
    void close(){
        closed=true;sp.unregisterOnSharedPreferenceChangeListener(listener);
        if(owner==this)owner=null;
        ready=null;
        WALL.execute(()->attempt=null);
    }
    static boolean loaded(){
        DesktopLoader d=owner;
        return d!=null&&d.running()&&d.matches(d.ready);
    }
    private boolean running(){return !closed&&owner==this&&enabled(ctx)&&desktop(ctx)&&!Live.desktopActive();}
    private boolean matches(Frame f){
        return f!=null && f.prior.equals(last(ctx,HOME)) && f.items.equals(sp.getString("items",""));
    }
    private void prepare(){
        if(!running()||matches(ready))return;
        ready=null;
        String snapshot=sp.getString("items","");
        String prior=last(ctx,HOME);
        List<String> ids=collect(all(ctx),HOME);
        if(ids.size()<2)return;
        ids.remove(prior);
        Collections.shuffle(ids,RANDOM);
        for(String id:ids){
            File f=file(ctx,id);
            long size=f.length();
            if(size<1||size>MAX_BYTES)continue;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
                byte[] bytes=new byte[(int)size];
                in.readFully(bytes);
                Frame candidate=new Frame(id,prior,snapshot,bytes);
                if(!running()||!matches(candidate))return;
                ready=candidate;
                sp.edit().putLong("preparedAt",System.currentTimeMillis()).apply();
                Log.i(TAG,"Desktop preload ready");
                return;
            }catch(IOException ignored){}catch(OutOfMemoryError tooLarge){return;}
        }
    }
    private int systemId(){
        try{return wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM);}
        catch(RuntimeException e){return -1;}
    }
    private boolean valid(ScreenMonitor watch,long token){
        return running()&&watch!=null&&watch.valid(token);
    }
    void rotate(ScreenMonitor watch,long token,boolean wake){
        if(!valid(watch,token))return;
        boolean retry=attempt!=null&&attempt.token==token;
        if(retry){
            if(!wake||attempt.checked)return;
            attempt.checked=true;
            if(attempt.done)return;
            // Never rotate a second time on wake. Retry only an unsuccessful
            // request with the same bytes, and respect intervening manual changes.
            int now=systemId();
            if(attempt.before>0&&now>0&&now!=attempt.before)return;
            if(!matches(attempt.frame))return;
        }else{
            attempt=new Attempt();attempt.token=token;attempt.checked=wake;
            prepare();
            Frame next=ready;
            if(!matches(next)){
                String prior=last(ctx,HOME);
                String items=sp.getString("items","");
                String key=desktopNext(all(ctx),prior,RANDOM);
                if(key==null||key.equals(prior)){
                    sp.edit().putString("error","请再添加一张不同的桌面照片").apply();return;
                }
                next=new Frame(key,prior,items,null);
            }
            attempt.frame=next;
            attempt.before=systemId();
        }
        Frame selected=attempt.frame;
        String phase=retry?"亮屏重试":wake?"亮屏补换":"熄屏更换";
        try(InputStream input=selected.jpeg!=null?new ByteArrayInputStream(selected.jpeg):
                new BufferedInputStream(new FileInputStream(file(ctx,selected.key)),65536)){
            if(!valid(watch,token)||!matches(selected))return;
            long start=SystemClock.elapsedRealtime();
            int response=wm.setStream(input,null,false,WallpaperManager.FLAG_SYSTEM);
            int observed=systemId();
            boolean changed=attempt.before>0&&observed>0&&observed!=attempt.before;
            if(!changed&&(response<=0||(attempt.before>0&&observed==attempt.before)))
                throw new IOException("wallpaper id unchanged");
            attempt.done=true;
            String note=phase+" · "+(selected.jpeg!=null?"已预加载":"从本机读取")+" · "+(SystemClock.elapsedRealtime()-start)+" 毫秒";
            Log.i(TAG,"Desktop applied token="+token+" wake="+wake+" retry="+retry+" cached="+(selected.jpeg!=null)+" systemId="+observed);
            sp.edit().putString("last"+HOME,selected.key).putLong("time"+HOME,System.currentTimeMillis())
                .putString("note",note).remove("error").apply();
            ready=null;
            attempt.frame=null;
            prepare();
        }catch(Exception e){
            Log.w(TAG,"Desktop request failed",e);
            sp.edit().putString("note",phase+"未成功").putString("error",wake?"桌面更换失败，请查看轮换帮助":"熄屏更换未成功，亮屏时将重试").apply();
        }
    }
}
