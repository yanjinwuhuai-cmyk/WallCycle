package app.shijing.wall;

import android.content.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.Display;

// Both sources run on the main looper. Re-read current state to reject stale broadcasts.
final class ScreenMonitor extends BroadcastReceiver implements DisplayManager.DisplayListener {
    interface Sleep {void onSleep(long token);}
    final Context context;
    final PowerManager power;
    final DisplayManager manager;
    final Shuffle.Cycle cycle;
    final Sleep callback;
    private volatile boolean closed;
    private final java.util.function.LongConsumer onWake;
    private final Shuffle.HomeCycle homeCycle=new Shuffle.HomeCycle();
    private boolean displayAsleep;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Runnable delayedWake=()->wakeHome();
    ScreenMonitor(Context ctx,Sleep handler){
        this(ctx,handler,null);
    }
    ScreenMonitor(Context ctx,Sleep handler,java.util.function.LongConsumer wake){
        context=ctx;callback=handler;onWake=wake;
        power=ctx.getSystemService(PowerManager.class);
        manager=ctx.getSystemService(DisplayManager.class);
        cycle=new Shuffle.Cycle(power.isInteractive());
        IntentFilter f=new IntentFilter(Intent.ACTION_SCREEN_OFF);f.addAction(Intent.ACTION_SCREEN_ON);
        if(Build.VERSION.SDK_INT>=33)ctx.registerReceiver(this,f,Context.RECEIVER_NOT_EXPORTED);
        else ctx.registerReceiver(this,f);
        manager.registerDisplayListener(this,new Handler(Looper.getMainLooper()));
    }
    boolean home(){return onWake!=null;}
    private void wakeHome(){
        main.removeCallbacks(delayedWake);
        if(closed||!power.isInteractive())return;
        displayAsleep=false;
        long token=homeCycle.wake(SystemClock.elapsedRealtime());
        if(token!=0)onWake.accept(token);
    }
    private void homeEvent(boolean broadcastOff){
        if(closed)return;
        Display d=manager.getDisplay(Display.DEFAULT_DISPLAY);
        int state=d==null?Display.STATE_UNKNOWN:d.getState();
        boolean dark=state==Display.STATE_OFF||state==Display.STATE_DOZE||state==Display.STATE_DOZE_SUSPEND;
        if(power.isInteractive()){
            // Some ROMs deliver SCREEN_OFF after waking. SCREEN_ON will recover it.
            if(!broadcastOff&&state==Display.STATE_ON&&(displayAsleep||homeCycle.sleeping())){
                displayAsleep=false;
                main.removeCallbacks(delayedWake);
                main.postDelayed(delayedWake,180);
            }
            return;
        }
        if(!broadcastOff&&!dark)return;
        main.removeCallbacks(delayedWake);
        displayAsleep=true;
        long token=homeCycle.sleep();
        if(token!=0)callback.onSleep(token);
    }
    private void handle(boolean broadcastOff){
        if(home()){homeEvent(broadcastOff);return;}
        if(closed)return;
        Display d=manager.getDisplay(Display.DEFAULT_DISPLAY);
        int state=d!=null?d.getState():Display.STATE_UNKNOWN;
        boolean interactive=power.isInteractive();
        if(interactive && (broadcastOff || state!=Display.STATE_ON))return;
        if(!interactive && !broadcastOff && state!=Display.STATE_OFF &&
            state!=Display.STATE_DOZE && state!=Display.STATE_DOZE_SUSPEND)return;
        long token=cycle.accept(interactive);
        if(token!=0)callback.onSleep(token);
    }
    void sleepHint(){
        if(!closed && !power.isInteractive())handle(true);
    }
    @Override public void onReceive(Context c,Intent i){
        if(Intent.ACTION_SCREEN_ON.equals(i.getAction())){
            if(home())wakeHome();else if(!closed && power.isInteractive())cycle.accept(true);
        }else if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))handle(true);
    }
    @Override public void onDisplayChanged(int id){if(id==Display.DEFAULT_DISPLAY)handle(false);}
    @Override public void onDisplayAdded(int id){}
    @Override public void onDisplayRemoved(int id){}
    boolean valid(long token){return !closed&&(home()?homeCycle.valid(token):cycle.valid(token)&&!power.isInteractive());}
    void close(){
        closed=true;main.removeCallbacks(delayedWake);homeCycle.close();cycle.close();manager.unregisterDisplayListener(this);context.unregisterReceiver(this);
    }
}
