package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Log;

public final class RotationService extends Service {
    static final String CHANNEL="quiet";
    static volatile boolean running;
    static void channel(Context c){
        NotificationChannel n=new NotificationChannel(CHANNEL,"壁纸轮换",NotificationManager.IMPORTANCE_LOW);
        n.setShowBadge(false);
        n.enableVibration(false);
        n.setSound(null,null);
        n.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        c.getSystemService(NotificationManager.class).createNotificationChannel(n);
    }
    static void enable(Context c){
        if(Shuffle.eligible(Library.all(c),Library.desktop(c)).size()<2){disable(c);return;}
        Library.prefs(c).edit().putBoolean("enabled",true).apply();
        if(Live.installed(c))return;
        try{c.startForegroundService(new Intent(c,RotationService.class));}
        catch(RuntimeException e){failure(c,e);}
    }
    private static void failure(Context c,RuntimeException e){
        Library.prefs(c).edit().putBoolean("enabled",false).putString("error","轮换未启动，请打开拾景重新开启").apply();
        Log.w("Shijing","Service could not start",e);
    }
    static void disable(Context c){
        Library.prefs(c).edit().putBoolean("enabled",false).apply();
        c.stopService(new Intent(c,RotationService.class));
    }
    private ScreenMonitor sensor;
    private DesktopLoader loader;
    private void wake(long token){
        ScreenMonitor watch=sensor;
        DesktopLoader current=loader;
        if(current==null||watch==null||!Library.enabled(this)||!Library.desktop(this))return;
        Library.prefs(this).edit().putLong("wakeAt",System.currentTimeMillis()).apply();
        Library.WALL.execute(()->current.rotate(watch,token,true));
    }
    private void sleep(long token){
        boolean home=Library.desktop(this);
        if(!Library.enabled(this)||(!home&&Live.active()))return;
        Context ctx=getApplicationContext();
        ScreenMonitor watch=sensor;
        DesktopLoader current=loader;
        if(watch==null||watch.home()!=home)return;
        PowerManager.WakeLock wl=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Shijing:rotate");
        wl.setReferenceCounted(false);
        wl.acquire(10000L);
        Library.prefs(ctx).edit().putLong("sleepAt",System.currentTimeMillis()).apply();
        Library.WALL.execute(()->{
            try{
                if(home&&current!=null)current.rotate(watch,token,false);
                else if(!home&&watch.valid(token)&&Library.enabled(ctx)&&!Live.active())
                    Library.applyStaticImage(ctx,null,watch,token,false);
            }finally{if(wl.isHeld())wl.release();}
        });
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null && "pause".equals(intent.getAction())){
            disable(this); return START_NOT_STICKY;
        }
        try{
            channel(this);
            PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
            PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,RotationService.class).setAction("pause"),PendingIntent.FLAG_IMMUTABLE);
            Notification note=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.notify)
                .setContentTitle("熄屏换壁纸已开启").setContentText(Library.desktop(this)?"仅桌面 · 锁屏保持不变":"锁屏和桌面同图")
                .setShowWhen(false).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_SECRET)
                .setCategory(Notification.CATEGORY_SERVICE).setContentIntent(open)
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"关闭轮换",pause).build()).build();
            startForeground(43,note);
            if(!Library.enabled(this)||Library.all(this).isEmpty()){
                disable(this);return START_NOT_STICKY;
            }
            boolean home=Library.desktop(this);
            if(sensor!=null&&sensor.home()!=home)detach();
            if(sensor==null){
                if(Live.installed(this)){stopSelf();return START_NOT_STICKY;}
                if(home)loader=new DesktopLoader(this);
                sensor=new ScreenMonitor(this,this::sleep,home?this::wake:null);
                Library.prefs(this).edit().putLong("startedAt",System.currentTimeMillis()).apply();
                running=true;
            }
            return START_STICKY;
        }catch(RuntimeException e){
            failure(this,e);stopSelf();return START_NOT_STICKY;
        }
    }
    private void detach(){
        running=false;
        if(sensor!=null){sensor.close();sensor=null;}
        if(loader!=null){loader.close();loader=null;}
    }
    @Override public void onDestroy(){
        detach();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
