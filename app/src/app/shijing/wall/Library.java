package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.WindowManager;
import android.util.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static app.shijing.wall.Shuffle.*;

final class Library {
    static final String[] SAMPLES={"peak","coast","tide"};
    static final String[] TITLES={"雪山初照","晴日海角","潮汐"};
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    static final ExecutorService THUMBS=Executors.newFixedThreadPool(2);
    static final LruCache<String,Bitmap> CACHE=new LruCache<String,Bitmap>(18*1024*1024) {
        @Override protected int sizeOf(String key,Bitmap value){return value.getByteCount();}
    };
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("scenes",0);}
    static boolean desktop(Context c){return prefs(c).getBoolean("desktop",false);}
    static int target(Context c){return desktop(c)?HOME:BOTH;}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static String last(Context c,int side){return prefs(c).getString("last"+side,"");}
    static synchronized LinkedHashMap<String,Integer> all(Context c){
        LinkedHashMap<String,Integer> out=new LinkedHashMap<>();
        try {
            JSONArray arr=new JSONArray(prefs(c).getString("items","[]"));
            for(int i=0;i<arr.length();i++){
                JSONArray entry=arr.getJSONArray(i);
                String id=entry.getString(0);
                if(file(c,id).exists())out.put(id,entry.getInt(1));
            }
        }catch(JSONException ignored){}
        return out;
    }
    private static void save(Context c,Map<String,Integer> list){
        JSONArray result=new JSONArray();
        for(Map.Entry<String,Integer> e:list.entrySet())result.put(new JSONArray().put(e.getKey()).put(e.getValue().intValue()));
        prefs(c).edit().putString("items",result.toString()).apply();
        if(enabled(c) && eligible(list,desktop(c)).size()<2) RotationService.disable(c);
    }
    static synchronized void change(Context c,Collection<String> ids,int to){
        Map<String,Integer> list=all(c);
        for(String k:ids)if(list.containsKey(k)){
            if(to==0)list.remove(k); else list.put(k,to);
        }
        save(c,list);
        if(to==0) for(String k:ids){
            file(c,k).delete();
            CACHE.remove(k);
        }
    }
    static File file(Context c,String id){return new File(c.getFilesDir(),id+".jpg");}
    static Bitmap image(Context c,String id,int size)throws IOException{
        ImageDecoder.Source src=id.length()<10?ImageDecoder.createSource(c.getAssets(),id+".png"):ImageDecoder.createSource(file(c,id));
        return ImageDecoder.decodeBitmap(src,(d,info,s)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            if(w>size)d.setTargetSize(size,Math.round((float)size*h/w));
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }
    // Normalize once. The service streams the cached picture without allocating a bitmap on each lock.
    static Bitmap normalize(Context c,Uri uri,String sample) throws Exception{
        DisplayMetrics dm=new DisplayMetrics();
        c.getSystemService(WindowManager.class).getDefaultDisplay().getRealMetrics(dm);
        int sw=Math.min(dm.widthPixels,dm.heightPixels),sh=Math.max(dm.widthPixels,dm.heightPixels);
        int w=Math.min(sw,1440), h=Math.min(Math.round((float)sh*w/sw),3400);
        ImageDecoder.Source source=uri==null?ImageDecoder.createSource(c.getAssets(),sample+".png"):ImageDecoder.createSource(c.getContentResolver(),uri);
        return ImageDecoder.decodeBitmap(source,(d,info,s)->{
            int iw=info.getSize().getWidth(),ih=info.getSize().getHeight();
            float scale=Math.max((float)w/iw,(float)h/ih);
            int tw=Math.max(w,Math.round(iw*scale)), th=Math.max(h,Math.round(ih*scale));
            if((long)tw*th>36000000L)throw new IllegalArgumentException("图片比例过大");
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            d.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB));
            d.setTargetSize(tw,th);
            int x=(tw-w)/2,y=(th-h)/2;
            d.setCrop(new Rect(x,y,x+w,y+h));
        });
    }
    static boolean add(Context c,Uri uri,String sample,int side) throws Exception{
        Bitmap b=normalize(c,uri,sample);
        File tmp=new File(c.getFilesDir(),"adding.tmp");
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            try(OutputStream out=new DigestOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)),digest)){
                if(!b.compress(Bitmap.CompressFormat.JPEG,96,out))throw new IOException();
            }
            String id=android.util.Base64.encodeToString(digest.digest(),android.util.Base64.URL_SAFE|android.util.Base64.NO_WRAP|android.util.Base64.NO_PADDING);
            synchronized(Library.class){
                Map<String,Integer> list=all(c);
                int before=list.getOrDefault(id,0);
                if(before==0 && !tmp.renameTo(file(c,id)))throw new IOException();
                list.put(id,before|side);
                save(c,list);
                return before!=(before|side);
            }
        }finally{ b.recycle();tmp.delete(); }
    }
    static final ExecutorService WALL=Executors.newSingleThreadExecutor();
    static final Random RANDOM=new Random();
    static String choose(Context c){
        return desktop(c)?desktopNext(all(c),last(c,HOME),RANDOM):next(all(c),last(c,LOCK),last(c,HOME),RANDOM);
    }
    static void recordDesktop(Context c,String id,String note){
        prefs(c).edit().putString("last"+HOME,id).putLong("time"+HOME,System.currentTimeMillis())
            .putString("note",note).remove("error").apply();
    }
    static void record(Context c,String id,String note){
        long stamp=System.currentTimeMillis();
        prefs(c).edit().putString("last"+LOCK,id).putString("last"+HOME,id)
            .putLong("time"+LOCK,stamp).putLong("time"+HOME,stamp)
            .putString("note",note).remove("error").apply();
    }
    static String applyStaticImage(Context c,String key,ScreenMonitor watch,long token,boolean home){
        if(desktop(c)!=home)return "模式已改变";
        String id=key==null?choose(c):key;
        if(id==null||!eligible(all(c),home).contains(id))return home?"请先加入桌面照片":"请先加入同步照片";
        if(watch!=null&&(home||id.equals(last(c,LOCK)))&&id.equals(last(c,HOME)))return "请添加更多照片";
        try(InputStream in=new BufferedInputStream(new FileInputStream(file(c,id)),65536)){
            WallpaperManager wm=WallpaperManager.getInstance(c);
            if(!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed())throw new SecurityException();
            if(watch!=null && (!enabled(c)||(!home&&Live.active())||!watch.valid(token))){
                prefs(c).edit().putString("note","已亮屏或已暂停，取消待处理的更换").apply();
                return "已取消";
            }
            long start=SystemClock.elapsedRealtime();
            if(desktop(c)!=home)return "模式已改变";
            int which=home?WallpaperManager.FLAG_SYSTEM:(WallpaperManager.FLAG_SYSTEM|WallpaperManager.FLAG_LOCK);
            int result=wm.setStream(in,null,false,which);
            if(result<=0)throw new IOException();
            String status=(watch==null?"手动":"熄屏")+(home?"仅桌面":"同图")+" · 系统返回用时 "+(SystemClock.elapsedRealtime()-start)+" 毫秒";
            if(watch!=null && !watch.valid(token))status+="，返回时已亮屏";
            if(home)prefs(c).edit().putString("last"+HOME,id).putLong("time"+HOME,System.currentTimeMillis())
                .putString("note",status).remove("error").apply();
            else record(c,id,status);
            return "";
        }catch(Exception ex){
            Log.w("Shijing","Failed to apply shared wallpaper",ex);
            String problem=home?"未能更换桌面，请检查壁纸设置":"未能同步，请检查系统壁纸设置";
            prefs(c).edit().putString("error",problem).apply();
            return problem;
        }
    }
}
