package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.provider.*;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.*;
import static app.shijing.wall.Shuffle.*;
import static app.shijing.wall.Library.*;

abstract class Actions extends Kit {
    int side=BOTH,filter=BOTH;
    boolean busy;
    String progress="";
    abstract void draw();
    private void start(String msg){busy=true;progress=msg;draw();}
    private void finishOp(String msg){
        runOnUiThread(()->{
            busy=false;
            if(!isDestroyed()&&!isFinishing()){draw();toast(msg);}
        });
    }
    void switchScope(boolean home){
        if(busy||home==desktop(this))return;
        boolean wasLive=Live.installed(this);
        String text=home?"熄屏轮换和「换一张」都只设置桌面，保留现有锁屏。新照片默认只用于桌面。"
            :"从「锁屏和桌面」分组中选同一张照片用于两边。仅桌面的照片不会自动加入锁屏。";
        if(home&&wasLive)text+="\n\n将退出动态同图，并立即把当前画面设为静态桌面。";
        if(home)text+="\n\n如手机开启了系统锁屏轮播，请单独关闭它。";
        confirm(home?"仅更换桌面":"锁屏和桌面同图",text,"确认切换",()->{
            boolean keep=enabled(this);
            String visible=Live.frame();
            String pin=visible.isEmpty()?last(this,LOCK):visible;
            RotationService.disable(this);
            prefs(this).edit().putBoolean("desktop",home).putString("frozenLock",home?pin:"").remove("error").apply();
            filter=home?HOME:BOTH;
            if(keep&&eligible(all(this),home).size()>=2)RotationService.enable(this);
            draw();
            if(home&&wasLive&&!pin.isEmpty()&&eligible(all(this),true).contains(pin))applyStatic(pin,false);
            else if(keep&&!enabled(this))toast("当前分组不足两张，请添加后重新开启轮换");
        });
    }
    void manual(String id,int to){
        if(busy)return;
        if(id!=null && (to&target(this))!=target(this)){toast("请先更改照片分组");return;}
        if(Live.installed(this)){
            String key=id==null?choose(this):id;
            if(key==null){toast("请先加入照片");return;}
            if(desktop(this)){
                if(Live.desktopBlocked()){liveSettings();return;}
                recordDesktop(this,key,"动态桌面 · 手动选择");
            }else record(this,key,"动态壁纸 · 手动选择");
            draw();return;
        }
        applyStatic(id,false);
    }
    void applyStatic(String id,boolean exitLive){
        boolean home=desktop(this);start(home?"正在设置桌面…":"正在同步壁纸…");Context c=getApplicationContext();
        WALL.execute(()->{
            String err=applyStaticImage(c,id,null,0,home);
            finishOp(err.isEmpty()?(home?"已提交桌面壁纸":"已提交同一张壁纸"):err);
            if(exitLive&&err.isEmpty())runOnUiThread(()->{
                if(!isDestroyed()&&!isFinishing()&&enabled(this)){
                    try{startForegroundService(new Intent(this,RotationService.class));}
                    catch(RuntimeException ignored){toast("请重新开启轮换");}
                }
            });
        });
    }
    void needShared(){
        if(desktop(this)){
            LinearLayout panel=sheet("选择桌面照片");
            explain(panel,"「仅桌面」和「锁屏和桌面」分组里的照片都能用。至少需要 2 张不同照片才能随机轮换。");
            primary(panel,"添加桌面照片",()->pick(HOME));
            add(panel,pill(0,"加入 3 张精选壁纸",TEAL,WHITE,15,()->importSamples(null,HOME)),FULL,52);
            return;
        }
        LinearLayout body=sheet("选择同步照片");
        explain(body,"至少需要 2 张标为「锁屏和桌面」的照片。旧版中仅用于一侧的照片仍保留在图库，加入同步前不会参与轮换。");
        Map<String,Integer> items=all(this);
        if(items.size()>=2&&shared(items).size()!=items.size()){
            primary(body,"将全部 "+items.size()+" 张设为同步",()->confirm("同步全部照片","这些照片都可能显示在解锁前的锁屏上。也可以返回首页，点「管理」只选择部分照片。","确认同步",()->{
                change(this,items.keySet(),BOTH);draw();autoClicked();
            }));
        }
        primary(body,"从相册添加",()->pick(BOTH));
        add(body,pill(0,"加入 3 张精选壁纸",TEAL,WHITE,15,()->importSamples(null,BOTH)),FULL,52);
    }
    void autoClicked(){
        if(enabled(this)){
            RotationService.disable(this);draw();toast("已关闭轮换，保留当前壁纸");return;
        }
        boolean home=desktop(this);
        int n=eligible(all(this),home).size();
        if(n<2){needShared();return;}
        String msg=home?"提前读好下一张照片，熄屏时更换桌面。若错过熄屏通知，亮屏时补换一次。不修改锁屏。":"每次熄屏，从 "+n+" 张同步照片里只选一张，同时用于锁屏和桌面。亮屏、解锁时不再抽取。关闭后保留当前壁纸。";
        confirm(home?"开启桌面轮换":"开启同图轮换",msg,"开启轮换",()->{
            prefs(this).edit().remove("error").apply();
            RotationService.enable(this);draw();
        });
    }
    void separateLock(){
        LinearLayout panel=sheet("选择固定锁屏");
        explain(panel,"系统把动态桌面同时用于锁屏，拾景已暂停显示桌面照片。请选择一张允许公开显示的照片，单独设为锁屏。之后只轮换桌面。");
        explain(panel,"也可以在手机相册里把原来的照片设为「仅锁屏」，再回到拾景查看状态。");
        primary(panel,"从相册选一张设为锁屏",()->{
            close();
            if(Build.VERSION.SDK_INT>=33){
                try{startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"),74);return;}
                catch(RuntimeException ignored){}
            }
            try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),74);}
            catch(RuntimeException ignored){toast("请在相册中单独设置锁屏");}
        });
        add(panel,pill(0,"返回动态桌面设置",TEAL,WHITE,15,this::liveSettings),FULL,50);
    }
    private void setFixedLock(Uri uri){
        if(uri==null||!desktop(this)||!Live.desktopBlocked())return;
        start("正在固定锁屏…");
        Context ctx=getApplicationContext();
        WALL.execute(()->{
            android.graphics.Bitmap b=null;
            try{
                b=normalize(ctx,uri,null);
                if(!desktop(ctx)||!Live.desktopBlocked()){finishOp("系统已分开桌面和锁屏");return;}
                int result=WallpaperManager.getInstance(ctx).setBitmap(b,null,false,WallpaperManager.FLAG_LOCK);
                if(result<=0)throw new java.io.IOException();
                prefs(ctx).edit().remove("frozenLock").remove("last"+LOCK).putLong("time"+LOCK,System.currentTimeMillis()).apply();
                finishOp("已提交固定锁屏");
            }catch(Exception|OutOfMemoryError e){finishOp("未能设置，请在相册中单独设置锁屏");}
            finally{if(b!=null)b.recycle();}
        });
    }
    void liveSettings(){
        if(desktop(this)){
            if(Build.VERSION.SDK_INT<34){
                toast("独立动态桌面需要安卓 14 或以上，当前可用静态轮换");return;
            }
            boolean applied=Live.installed(this);
            List<String> pool=collect(all(this),HOME);
            if(!applied&&pool.size()<2){needShared();return;}
            LinearLayout panel=sheet("动态桌面");
            explain(panel,"由系统壁纸服务预先解码下一张图片。熄屏时切换画面，回到桌面时直接显示，不需要重新打开拾景。");
            explain(panel,"在系统预览里点「设置壁纸」，只选「桌面」或「主屏幕」。少数系统仍会替换锁屏，开始前请保留原锁屏照片。若没有仅桌面选项，请返回。");
            explain(panel,"应用后自动开启轮换。部分 vivo 系统的界面质感可能随动态壁纸变化，可随时切回静态桌面。");
            if(Live.desktopBlocked())primary(panel,"选择固定锁屏",this::separateLock);
            primary(panel,applied?"重新打开系统预览":"打开系统预览",()->{
                close();
                if(collect(all(this),HOME).size()<2){needShared();return;}
                Intent picker=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,DesktopLive.class));
                try{startActivityForResult(picker,73);}
                catch(RuntimeException unsupported){toast("系统未提供动态壁纸预览，仍使用当前模式");}
            });
            if(applied)add(panel,pill(0,"切回静态桌面",TEAL,WHITE,15,()->{
                close();String key=last(this,HOME);
                if(pool.isEmpty()){toast("请先添加一张桌面照片");return;}
                applyStatic(pool.contains(key)?key:pool.get(0),true);
            }),FULL,52);
            return;
        }
        if(shared(all(this)).size()<2){needShared();return;}
        boolean live=Live.installed(this);
        LinearLayout panel=sheet("动态壁纸模式");
        explain(panel,"部分 vivo 机型的界面质感可能受动态壁纸影响。熄屏时切换画面，解锁时沿用同一张。若原来的静态模式有延迟，可以试用此模式。");
        explain(panel,"在系统预览中选择「锁屏和桌面」。如果只有桌面选项，请返回并使用静态模式。应用后会开启同图轮换。");
        primary(panel,live?"重新打开系统预览":"打开系统预览",()->{
            close();
            Intent picker=new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,new ComponentName(this,Live.class));
            try{startActivityForResult(picker,72);}
            catch(RuntimeException unsupported){toast("系统未提供动态壁纸预览，请使用静态模式");}
        });
        if(live)add(panel,pill(0,"改用静态同图",TEAL,WHITE,15,()->{
            close();String key=last(this,LOCK);
            applyStatic(shared(all(this)).contains(key)?key:null,true);
        }),FULL,52);
    }
    interface Choice {void take(int kind);}
    void targets(String title,int current,Choice action){
        LinearLayout body=sheet(title);
        for(int kind:new int[]{BOTH,LOCK,HOME}){
            LinearLayout option=row();pad(option,16,0);
            surface(option,current==kind?SOFT:PALE,17,0);
            add(option,ico(kind==BOTH?R.drawable.ic_image:kind==LOCK?R.drawable.ic_lock:R.drawable.ic_home,TEAL),22,22);
            space(option,13);flex(option,label(kind==BOTH?"锁屏和桌面":kind==LOCK?"仅锁屏":"仅桌面",16,INK,true),AUTO);
            add(option,ico(R.drawable.ic_next,SUB),18,18);
            add(body,tap(option,17,()->{close();action.take(kind);}),FULL,60);space(body,9);
        }
    }
    void chooseImport(int pre){pick(target(this));}
    void chooseSamples(String name,int pre){if(!busy)importSamples(name,target(this));}
    void pick(int target){
        close();side=target;
        if(Build.VERSION.SDK_INT>=33){
            try{
                Intent i=new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
                i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX,MediaStore.getPickImagesMaxLimit());
                startActivityForResult(i,71);return;
            }catch(RuntimeException ignored){}
        }
        try{
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true),71);
        }catch(ActivityNotFoundException ex){toast("找不到系统照片选择器");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==74){
            if(result==RESULT_OK&&data!=null)setFixedLock(data.getData());
            return;
        }
        if(request==73){
            if(desktop(this)&&result==RESULT_OK && collect(all(this),HOME).size()>=2){
                prefs(this).edit().putBoolean("enabled",true).apply();
                if(Live.installed(this)){
                    stopService(new Intent(this,RotationService.class));
                    if(!Live.desktopBlocked())prefs(this).edit().remove("error").apply();
                    else separateLock();
                }
                draw();
            }
            return;
        }
        if(request==72){
            if(!desktop(this) && result==RESULT_OK && shared(all(this)).size()>=2){
                prefs(this).edit().putBoolean("enabled",true).remove("error").apply();
                if(Live.installed(this))stopService(new Intent(this,RotationService.class));
                draw();
            }
            return;
        }
        if(request!=71||result!=RESULT_OK||data==null)return;
        Set<Uri> incoming=new LinkedHashSet<>();
        if(data.getData()!=null)incoming.add(data.getData());
        ClipData clip=data.getClipData();
        if(clip!=null)for(int i=0;i<clip.getItemCount();i++)incoming.add(clip.getItemAt(i).getUri());
        incoming.remove(null);
        if(!incoming.isEmpty())importAll(new ArrayList<>(incoming),side);
    }
    void importSamples(String name,int target){
        close();importAll(name==null?Arrays.asList(SAMPLES):Collections.singletonList(name),target);
    }
    private void importAll(List<?> files,int target){
        if(busy)return;
        filter=target;start("正在添加 "+files.size()+" 张照片…");
        Context ctx=getApplicationContext();
        IO.execute(()->{
            int changed=0,failed=0;
            for(Object item:files){
                try{
                    if(Library.add(ctx,item instanceof Uri?(Uri)item:null,item instanceof String?(String)item:null,target))changed++;
                }catch(Exception|OutOfMemoryError ex){
                    failed++;Log.w("Shijing","Import failed: "+ex.getClass().getSimpleName());
                }
            }
            finishOp(failed>0?"已加入 "+changed+" 张，"+failed+" 张无法导入":changed==0?"照片已在该分组":"已加入 "+changed+" 张壁纸");
        });
    }
    void big(LinearLayout group,String key,int scene){
        int h=Math.min(386,Math.round(getResources().getDisplayMetrics().heightPixels/getResources().getDisplayMetrics().density*.43f));
        Scene picture=new Scene(this,key,scene,true);clip(picture,18);
        add(group,picture,Math.round(h*.48f),h);space(group,14);
    }
    void details(String key,int which){
        LinearLayout body=sheet(which==BOTH?"锁屏和桌面":which==HOME?"桌面壁纸":"锁屏壁纸");
        big(body,key,0);
        if(desktop(this)){
            if((which&HOME)!=0)primary(body,"立即设为桌面",()->{close();manual(key,which);});
            else primary(body,"也加入桌面分组",()->{close();change(this,Collections.singleton(key),BOTH);draw();});
        }else if(which==BOTH)primary(body,"立即设为锁屏和桌面",()->{close();manual(key,BOTH);});
        else primary(body,"加入同步轮换",()->{close();change(this,Collections.singleton(key),BOTH);draw();});
        space(body,8);
        LinearLayout tools=row();
        flex(tools,pill(R.drawable.ic_edit,"更改分组",TEAL,SOFT,14,()->targets("用作",which,to->{
            change(this,Collections.singleton(key),to);filter=to;draw();
        })),46);space(tools,10);
        flex(tools,pill(R.drawable.ic_trash,"移除",RED,PALE,14,()->confirm("移除这张壁纸","从拾景中移除，不会删除手机相册里的原图，也不会清除已应用的系统壁纸。","确认移除",()->{
            change(this,Collections.singleton(key),0);draw();
        })),46);
        add(body,tools,FULL,AUTO);
    }
    void samples(LinearLayout body,int inside){
        LinearLayout cards=row();
        for(int i=0;i<3;i++){
            if(i>0)space(cards,10);
            String id=SAMPLES[i],name=TITLES[i];
            FrameLayout tile=new FrameLayout(this);clip(tile,17);
            add(tile,new Scene(this,id,0,false),FULL,FULL);
            TextView tag=label(name,13,WHITE,true);tag.setGravity(Gravity.BOTTOM|Gravity.LEFT);pad(tag,11,11);
            tag.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0,0xb40a1927}));
            tile.addView(tag,new FrameLayout.LayoutParams(FULL,dp(55),Gravity.BOTTOM));
            ImageView plus=ico(R.drawable.ic_plus,WHITE);pad(plus,4,4);surface(plus,0x50112633,20,0);
            FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(dp(25),dp(25),Gravity.TOP|Gravity.RIGHT);
            params.setMargins(0,dp(8),dp(8),0);tile.addView(plus,params);
            flex(cards,tap(tile,17,()->{
                if(busy)return;
                LinearLayout b=sheet(name);big(b,id,0);
                primary(b,"加入轮换",()->chooseSamples(id,BOTH));
            }),FULL);
        }
        add(body,cards,FULL,Math.round((inside-20)*.46f));
    }
    private void setting(LinearLayout body,int icon,String text,String small,View end,Runnable action){
        LinearLayout cell=row();pad(cell,10,9);
        add(cell,ico(icon,TEAL),22,22);space(cell,13);
        LinearLayout names=column();
        add(names,label(text,15,INK,true),FULL,AUTO);
        if(small!=null){space(names,5);add(names,label(small,12.5f,SUB,false),FULL,AUTO);}
        flex(cell,names,AUTO);space(cell,7);
        if(end==null)add(cell,ico(R.drawable.ic_next,SUB),17,17);else add(cell,end,44,26);
        add(body,tap(cell,16,action),FULL,AUTO);space(body,7);
    }
    private void system(Intent action){
        try{startActivity(action);}
        catch(RuntimeException ex){
            try{startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException missing){toast("请从系统设置中进入拾景的应用信息");}
        }
    }
    void settings(){
        LinearLayout panel=sheet("设置");
        setting(panel,R.drawable.ic_shuffle,"动态壁纸模式",desktop(this)?(Live.installed(this)?"动态桌面已应用 · 点击管理":"启用动态桌面，直接显示预载图片"):Live.installed(this)?"已应用 · 点击管理":"预加载下一张，减少亮屏延迟",null,this::liveSettings);
        boolean restart=prefs(this).getBoolean("restart",true);
        setting(panel,R.drawable.ic_power,"重启后继续轮换","仅在轮换开启时生效",toggle(restart,false),()->{
            prefs(this).edit().putBoolean("restart",!restart).apply();settings();
        });
        setting(panel,R.drawable.ic_bell,"轮换通知","默认静音，可在系统中关闭",null,()->system(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())));
        setting(panel,R.drawable.ic_battery,"后台运行","查看应用信息和耗电管理",null,()->system(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        setting(panel,R.drawable.ic_image,"精选壁纸","随时添加内置的 3 张壁纸",null,()->{
            LinearLayout g=sheet("精选壁纸");samples(g,320);primary(g,"全部加入轮换",()->chooseSamples(null,target(this)));
        });
        setting(panel,R.drawable.ic_info,"轮换帮助","查看最近更换时间和 vivo 设置建议",null,this::help);
        space(panel,8);explain(panel,"拾景不显示在最近任务里。系统仍可能在运行列表中显示轮换服务。照片仅保存在本机，卸载后会清除应用内的副本。");
        add(panel,label("拾景  1.4   ·   离线使用",12,SUB,false),AUTO,AUTO);
    }
    void help(){
        LinearLayout panel=sheet("轮换帮助");
        if(desktop(this)){
            String state=!enabled(this)?"轮换已关闭":Live.installed(this)?(Live.desktopBlocked()?"请选择仅桌面":Live.deskReady()?"动态桌面已预加载":"动态桌面准备中"):!RotationService.running?"后台服务未运行":DesktopLoader.loaded()?"已预加载下一张":"正在准备下一张";
            explain(panel,"仅桌面 · "+state);
            java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("M 月 d 日  HH:mm:ss",Locale.CHINA);
            long started=prefs(this).getLong("startedAt",0),wake=prefs(this).getLong("wakeAt",0);
            if(started>0)explain(panel,"服务启动   "+fmt.format(new Date(started)));
            if(wake>0)explain(panel,"最近亮屏   "+fmt.format(new Date(wake)));
        }
        long sleep=prefs(this).getLong("sleepAt",0);
        if(sleep>0)explain(panel,"最近熄屏   "+new java.text.SimpleDateFormat("M 月 d 日  HH:mm:ss",Locale.CHINA).format(new Date(sleep)));
        String note=prefs(this).getString("note","");
        if(!note.isEmpty())explain(panel,note);
        for(int which:new int[]{LOCK,HOME}){
            long stamp=prefs(this).getLong("time"+which,0);
            String name=which==LOCK?"锁屏":"桌面";
            String when=stamp==0?"暂无记录":new java.text.SimpleDateFormat("M 月 d 日  HH:mm:ss",Locale.CHINA).format(new Date(stamp));
            explain(panel,name+"上次提交   "+when);
        }
        if(desktop(this)&&!Live.installed(this))explain(panel,"如果熄屏与亮屏时间均未更新，或每次回来服务都重新启动，请在系统中允许拾景后台运行。只收到亮屏通知时会补换一次。");
        explain(panel,"仅桌面模式会从「仅桌面」和「锁屏和桌面」中选图。只有标为「锁屏和桌面」的照片参与同步。可通过「管理 → 分组」将旧照片加入同步。静态模式下，已提交的请求仍可能在亮屏后才显示。");
        explain(panel,"长时间不用后停止轮换时，在手机设置中搜索「后台耗电管理」，允许拾景在后台运行。重启后没有恢复时，检查「自启动」权限。");
        explain(panel,"vivo 锁屏没变化时，在设置中搜索「阅图锁屏」，关闭其中的轮播壁纸，使用系统默认锁屏样式后再试。部分系统主题会单独管理锁屏。");
        explain(panel,"照片按竖屏比例居中裁切。预览中的时钟、图标仅供参考，实际样式由手机系统决定。");
        primary(panel,"打开系统设置",()->system(new Intent(Settings.ACTION_SETTINGS)));
    }
}
