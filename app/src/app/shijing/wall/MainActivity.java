package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.provider.Settings;
import java.util.*;
import static app.shijing.wall.Shuffle.*;
import static app.shijing.wall.Library.*;

public final class MainActivity extends Actions {
    private LinearLayout page;
    private ScrollView scroll;
    private int width,height,example;
    private boolean editing;
    private final Set<String> selected=new HashSet<>();
    private int limit=36;
    private final Runnable update=()->{if(!isFinishing()&&!isDestroyed())draw();};
    private final SharedPreferences.OnSharedPreferenceChangeListener listener=(p,k)->{
        if(!busy && scroll!=null){
            scroll.removeCallbacks(update);scroll.postDelayed(update,140);
        }
    };
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(state!=null){side=state.getInt("side",BOTH);filter=state.getInt("filter",BOTH);}
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        FrameLayout bg=new FrameLayout(this);bg.addView(background(),FULL,FULL);
        FrameLayout root=new FrameLayout(this);bg.addView(root,FULL,FULL);edge(getWindow(),root);
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(scroll,new FrameLayout.LayoutParams(FULL,FULL,Gravity.CENTER_HORIZONTAL));
        page=column();scroll.addView(page,FULL,AUTO);
        root.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB)->{
            int px=v.getWidth()-v.getPaddingLeft()-v.getPaddingRight();
            int wd=Math.min(550,Math.round(px/getResources().getDisplayMetrics().density));
            int ht=Math.round((v.getHeight()-v.getPaddingBottom()-v.getPaddingTop())/getResources().getDisplayMetrics().density);
            if(wd!=width||ht!=height){
                width=wd;height=ht;
                scroll.getLayoutParams().width=Math.min(dp(550),px);
                scroll.post(update);
            }
        });
        setContentView(bg);
        RotationService.channel(this);
    }
    @Override protected void onSaveInstanceState(Bundle b){
        b.putInt("side",side);b.putInt("filter",filter);super.onSaveInstanceState(b);
    }
    @Override protected void onResume(){
        super.onResume();
        if(enabled(this)&&!RotationService.running&&!Live.installed(this))RotationService.enable(this);
        prefs(this).registerOnSharedPreferenceChangeListener(listener);
        draw();
    }
    @Override protected void onPause(){
        prefs(this).unregisterOnSharedPreferenceChangeListener(listener);super.onPause();
    }
    @Override protected void onDestroy(){
        close();scroll.removeCallbacks(update);super.onDestroy();
    }
    @Override public void onBackPressed(){back();}
    private void back(){
        if(editing){editing=false;selected.clear();draw();}
        else finishAndRemoveTask();
    }
    @Override void draw(){
        if(width<=0||isDestroyed()||isFinishing())return;
        Map<String,Integer> contents=all(this);
        boolean empty=contents.isEmpty(),active=enabled(this),home=desktop(this);
        if(empty){filter=BOTH;editing=false;selected.clear();}
        page.removeAllViews();
        int edge=width<365?17:22;
        int inside=width-2*edge;
        page.setPadding(dp(edge),dp(height<735?7:14),dp(edge),dp(26));
        LinearLayout top=row();
        FrameLayout brand=new FrameLayout(this);surface(brand,TEAL,12,0);
        ImageView mark=ico(R.drawable.mark,0);
        brand.addView(mark,new FrameLayout.LayoutParams(dp(45),dp(45),Gravity.CENTER));
        add(top,brand,35,35);space(top,10);
        add(top,label("拾景",25,INK,true),AUTO,AUTO);gap(top);
        add(top,pill(R.drawable.ic_repeat,"换一张",INK,0xdfffffff,14,()->{
            if(busy)return;
            if(empty){
                example=(example+1)%3;
                draw();toast("仅切换预览，未修改系统壁纸");
            }else if(eligible(contents,home).isEmpty())needShared();
            else confirm("立即换一张",home?"随机更换桌面，锁屏保持不变。":"随机选一张同步照片，同时设为锁屏和桌面。","立即更换",()->manual(null,0));
        }),AUTO,41);
        space(top,9);add(top,circle(R.drawable.ic_settings,"设置",this::settings),42,42);
        add(page,top,FULL,48);
        space(page,height<740?15:22);
        LinearLayout hero=row();hero.setGravity(Gravity.CENTER);
        int split=width<360?14:18;
        int pw=Math.min((inside-split-10)/2,186);
        int ph=Math.round(pw*1.84f);
        if(height<735){ph=Math.max(215,Math.min(259,ph));pw=Math.min(pw,Math.round(ph*.56f));}
        add(hero,preview(LOCK,contents,pw,ph),pw,AUTO);space(hero,split);add(hero,preview(HOME,contents,pw,ph),pw,AUTO);
        hero.setClipChildren(false);page.setClipChildren(false);
        add(page,hero,FULL,AUTO);
        space(page,height<735?10:15);
        LinearLayout modes=row();surface(modes,0xffe1eeec,18,0);pad(modes,4,4);
        for(boolean option:new boolean[]{false,true}){
            boolean on=home==option;
            TextView label=label(option?"仅桌面":"锁屏和桌面同图",14,on?TEAL:SUB,on);
            label.setGravity(Gravity.CENTER);
            if(on)surface(label,WHITE,15,2);
            label.setSelected(on);
            flex(modes,tap(label,15,()->{
                if(!busy&&option!=desktop(this)){editing=false;selected.clear();switchScope(option);}
            }),39);
        }
        add(page,modes,FULL,47);space(page,12);
        LinearLayout auto=row();pad(auto,width<360?13:17,13);
        surface(auto,active?TEAL:WHITE,23,3);
        if(active){
            GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff119483,0xff07695e});
            gradient.setCornerRadius(dp(23));auto.setBackground(gradient);
        }
        ImageView shuffle=ico(R.drawable.ic_shuffle,active?WHITE:TEAL);pad(shuffle,10,10);
        surface(shuffle,active?0x30ffffff:SOFT,16,0);add(auto,shuffle,44,44);
        space(auto,13);
        LinearLayout copy=column();
        add(copy,label("熄屏换壁纸",17,active?WHITE:INK,true),FULL,AUTO);space(copy,4);
        int n=eligible(contents,home).size();
        boolean dynamic=home&&Live.installed(this);
        String state=!active?"待开启":dynamic?(Live.desktopBlocked()?"请重设":Live.deskReady()?"已预加载":"准备中"):DesktopLoader.loaded()?"已预加载":"正在准备";
        String detail=home?(n<2?"添加至少 2 张桌面照片":(dynamic?"动态桌面":"静态桌面")+" · "+n+" 张 · "+state):n<2?(empty?"锁屏和桌面共用同一张":"点此选择至少 2 张同步照片"):(Live.active()?"动态同图":"锁屏和桌面同图")+" · "+n+" 张";
        if(busy)detail=progress;
        add(copy,label(detail,12.5f,active?0xffd6f9ec:SUB,false),FULL,AUTO);
        flex(auto,copy,AUTO);space(auto,5);add(auto,toggle(active,true),48,28);
        auto.setContentDescription("熄屏换壁纸，"+(active?"已开启":"已关闭"));
        tap(auto,22,()->{if(!busy)autoClicked();});add(page,auto,FULL,AUTO);
        if(home&&Build.VERSION.SDK_INT>=34){
            space(page,10);
            add(page,pill(R.drawable.ic_home,dynamic?(Live.desktopBlocked()?"选择固定锁屏":"管理动态桌面"):"启用动态桌面",TEAL,SOFT,15,()->{if(!busy){if(Live.desktopBlocked())separateLock();else liveSettings();}}),FULL,46);
        }
        String err=prefs(this).getString("error","");
        if(!err.isEmpty()){
            space(page,12);TextView warning=label(err+"  ›",13,RED,false);
            add(page,tap(warning,12,()->{if(home&&Live.desktopBlocked())separateLock();else help();}),FULL,AUTO);
        }
        space(page,height<735?18:24);
        LinearLayout title=row();
        add(title,label(empty?"精选壁纸":"我的壁纸",20,INK,true),AUTO,AUTO);
        if(!empty){space(title,7);add(title,label(""+contents.size(),14,SUB,false),AUTO,AUTO);}
        gap(title);
        add(title,pill(R.drawable.ic_plus,"添加照片",WHITE,TEAL,14,()->{if(!busy){editing=false;selected.clear();chooseImport(filter);}}),AUTO,41);
        add(page,title,FULL,44);space(page,12);
        if(empty){
            samples(page,inside);
            space(page,12);add(page,pill(0,"将精选壁纸加入轮换",TEAL,SOFT,14,()->chooseSamples(null,BOTH)),FULL,46);
        }else gallery(contents,inside);
    }
    private View preview(int target,Map<String,Integer> items,int w,int h){
        boolean lock=target==LOCK;
        String name=lock?"锁屏":"桌面";
        if(lock&&desktop(this)){
            LinearLayout box=column();
            LinearLayout fixed=column();fixed.setGravity(Gravity.CENTER);surface(fixed,WHITE,26,5);
            GradientDrawable tone=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffdeefec,0xffe9f2fa,0xfffff3e3});
            tone.setStroke(dp(3),WHITE);tone.setCornerRadius(dp(26));fixed.setBackground(tone);
            ImageView icon=ico(R.drawable.ic_lock,TEAL);surface(icon,0xbfffffff,30,0);pad(icon,14,14);add(fixed,icon,54,54);
            space(fixed,14);add(fixed,label(Live.desktopBlocked()?"锁屏待设置":"保留原锁屏",15,INK,true),AUTO,AUTO);space(fixed,6);
            add(fixed,label("不参与轮换",12,SUB,false),AUTO,AUTO);
            add(box,fixed,FULL,h);space(box,6);
            TextView caption=label("锁屏 · 固定",14,SUB,true);caption.setGravity(Gravity.CENTER);
            add(box,caption,FULL,33);box.setClipChildren(false);
            return box;
        }
        List<String> pool=eligible(items,desktop(this));
        boolean demo=pool.isEmpty();
        String key=demo?SAMPLES[example]:pool.contains(last(this,desktop(this)?HOME:LOCK))?last(this,desktop(this)?HOME:LOCK):pool.get(pool.size()-1);
        LinearLayout outer=column();
        FrameLayout bezel=new FrameLayout(this);surface(bezel,WHITE,26,8);pad(bezel,3,3);
        Scene sc=new Scene(this,key,target,false);clip(sc,23);
        add(bezel,sc,FULL,FULL);
        add(outer,bezel,FULL,h);space(outer,6);
        LinearLayout cap=row();cap.setGravity(Gravity.CENTER);
        add(cap,ico(lock?R.drawable.ic_lock:R.drawable.ic_home,INK),16,16);space(cap,5);
        add(cap,label(name,14,INK,true),AUTO,AUTO);space(cap,6);
        add(cap,label(demo?"示例":pool.size()+" 张",12,SUB,false),AUTO,AUTO);
        space(cap,2);add(cap,ico(R.drawable.ic_next,SUB),12,12);add(outer,cap,FULL,33);
        outer.setClipChildren(false);outer.setContentDescription(name+"预览，"+(demo?"示例":pool.size()+"张"));
        return tap(outer,24,()->{
            if(busy)return;
            LinearLayout panel=sheet(name+"预览");
            big(panel,key,target);
            if(demo){
                explain(panel,"当前展示的是示例，未加入"+name+"轮换。");
                primary(panel,desktop(this)?"添加桌面照片":"添加同步照片",()->pick(Library.target(this)));
                add(panel,pill(0,"使用这张示例",TEAL,WHITE,15,()->importSamples(key,Library.target(this))),FULL,48);
            }else{
                primary(panel,desktop(this)?"立即设为桌面":"立即设为锁屏和桌面",()->{close();manual(key,Library.target(this));});
                add(panel,pill(0,"管理壁纸",TEAL,WHITE,15,()->{
                    close();filter=BOTH;editing=false;selected.clear();draw();
                    scroll.post(()->scroll.smoothScrollTo(0,dp(h+127)));
                }),FULL,48);
            }
        });
    }
    private void gallery(Map<String,Integer> items,int inside){
        LinearLayout tabs=row();
        for(int kind:new int[]{BOTH,LOCK,HOME}){
            boolean on=kind==filter;
            String txt=kind==BOTH?"全部":kind==LOCK?"锁屏":"桌面";
            TextView tab=label(txt,14,on?TEAL:SUB,on);tab.setGravity(Gravity.CENTER);
            if(on)surface(tab,SOFT,20,0);
            add(tabs,tap(tab,20,()->{filter=kind;limit=36;selected.clear();draw();}),56,35);
        }
        gap(tabs);
        add(tabs,pill(0,editing?"完成":"管理",TEAL,0,14,()->{editing=!editing;selected.clear();draw();}),AUTO,40);
        add(page,tabs,FULL,40);space(page,10);
        List<String> pool=collect(items,filter);Collections.reverse(pool);
        if(editing){
            LinearLayout jobs=row();surface(jobs,WHITE,18,0);
            add(jobs,pill(0,selected.size()==pool.size()?"取消全选":"全选",TEAL,0,13,()->{
                if(selected.size()==pool.size())selected.clear();else selected.addAll(pool);draw();
            }),AUTO,44);gap(jobs);
            add(jobs,label("已选 "+selected.size(),13,SUB,false),AUTO,AUTO);gap(jobs);
            add(jobs,pill(0,"分组",TEAL,0,13,()->{
                if(selected.isEmpty()){toast("请先选择照片");return;}
                targets("更改所选照片的用途",filter,k->{change(this,selected,k);selected.clear();editing=false;filter=k;draw();});
            }),AUTO,44);
            add(jobs,pill(0,"移除",RED,0,13,()->{
                if(selected.isEmpty()){toast("请先选择照片");return;}
                confirm("移除 "+selected.size()+" 张照片","从拾景的两个分组中移除，不会删除手机相册中的原图。","确认移除",()->{
                    change(this,selected,0);editing=false;selected.clear();draw();
                });
            }),AUTO,44);
            add(page,jobs,FULL,AUTO);space(page,10);
        }
        if(pool.isEmpty()){
            add(page,pill(R.drawable.ic_plus,desktop(this)?"添加桌面照片":"添加同步照片",TEAL,SOFT,14,()->chooseImport(filter)),FULL,72);
            return;
        }
        int h=(inside-20)*4/9;LinearLayout photos=null;
        for(int i=0;i<Math.min(limit,pool.size());i++){
            if(i%3==0){photos=row();add(page,photos,FULL,h);space(page,10);}else space(photos,10);
            String key=pool.get(i);int kind=items.get(key);
            FrameLayout box=new FrameLayout(this);
            Scene photo=new Scene(this,key,0,false);clip(photo,16);add(box,photo,FULL,FULL);
            LinearLayout badge=row();pad(badge,6,4);
            boolean on=selected.contains(key);
            surface(badge,editing&&on?TEAL:0x850b2028,16,0);
            if(editing){
                if(on)add(badge,ico(R.drawable.ic_check,WHITE),14,14);else space(badge,14);
                if(on){GradientDrawable stroke=round(0,16);stroke.setStroke(dp(3),TEAL);photo.setForeground(stroke);}
            }else{
                if((kind&LOCK)!=0)add(badge,ico(R.drawable.ic_lock,WHITE),13,13);
                if(kind==BOTH)space(badge,3);
                if((kind&HOME)!=0)add(badge,ico(R.drawable.ic_home,WHITE),13,13);
            }
            FrameLayout.LayoutParams at=new FrameLayout.LayoutParams(AUTO,AUTO,Gravity.TOP|Gravity.RIGHT);at.setMargins(0,dp(7),dp(7),0);
            box.addView(badge,at);box.setContentDescription("壁纸 "+(i+1)+(kind==BOTH?" 锁屏和桌面":kind==HOME?" 桌面":" 锁屏")+(on?" 已选":""));
            flex(photos,tap(box,16,()->{
                if(busy)return;
                if(editing){if(!selected.add(key))selected.remove(key);draw();}
                else details(key,kind);
            }),FULL);
        }
        for(int i=Math.min(limit,pool.size());i%3!=0;i++){space(photos,10);gap(photos);}
        if(pool.size()>limit)add(page,pill(0,"加载更多",TEAL,SOFT,14,()->{limit+=36;draw();}),FULL,48);
    }
}
