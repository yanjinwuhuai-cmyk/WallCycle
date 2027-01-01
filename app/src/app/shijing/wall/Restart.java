package app.shijing.wall;

import android.content.*;

public final class Restart extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i){
        if(Library.enabled(c) && Library.prefs(c).getBoolean("restart",true)
            && (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())||Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction()))){
            RotationService.enable(c);
        }else if(Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())){
            Library.prefs(c).edit().putBoolean("enabled",false).apply();
        }
    }
}
