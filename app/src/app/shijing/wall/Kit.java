package app.shijing.wall;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import static android.view.Gravity.*;
import static android.view.ViewGroup.LayoutParams.*;

abstract class Kit extends Activity {
    static final int INK=0xff152f32,SUB=0xff607b7b,SOFT=0xffe1f4ee,TEAL=0xff08796c,WHITE=Color.WHITE,RED=0xffb34544,PALE=0xfff2f6f5;
    static final int FULL=MATCH_PARENT,AUTO=WRAP_CONTENT;
    int dp(float n){return n<0?(int)n:(int)(n*getResources().getDisplayMetrics().density+.5f);}
    void space(ViewGroup group,int n){add(group,new Space(this),n,n);}
    <T extends View> T add(ViewGroup box,T v,int width,int height){
        box.addView(v,dp(width),dp(height));return v;
    }
    void flex(LinearLayout line,View v,int height){
        line.addView(v,new LinearLayout.LayoutParams(0,dp(height),1));
    }
    void gap(LinearLayout group){flex(group,new Space(this),1);}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    LinearLayout line(boolean vertical){
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        l.setGravity(vertical?CENTER_HORIZONTAL:CENTER_VERTICAL);
        return l;
    }
    LinearLayout row(){return line(false);}
    LinearLayout column(){return line(true);}
    TextView label(String s,float size,int color,boolean strong){
        TextView t=new TextView(this);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(CENTER_VERTICAL);
        t.setIncludeFontPadding(false);
        if(strong)t.getPaint().setFakeBoldText(true);
        t.setLineSpacing(0,1.15f);
        return t;
    }
    GradientDrawable round(int color,float radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    void surface(View v,int color,int radius,float elev){
        v.setBackground(round(color,radius));v.setElevation(dp(elev));
        v.setOutlineAmbientShadowColor(0xff599687);v.setOutlineSpotShadowColor(0xff539282);
    }
    void clip(View v,int r){
        v.setOutlineProvider(new ViewOutlineProvider(){
            @Override public void getOutline(View view,Outline out){out.setRoundRect(0,0,view.getWidth(),view.getHeight(),dp(r));}
        });
        v.setClipToOutline(true);
    }
    <T extends View> T tap(T v,int radius,Runnable action){
        v.setFocusable(true);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x230b574e),null,round(WHITE,radius)));
        v.setOnClickListener(x->action.run());return v;
    }
    ImageView ico(int icon,int color){
        ImageView im=new ImageView(this);im.setImageResource(icon);
        if(color!=0)im.setColorFilter(color);
        im.setScaleType(ImageView.ScaleType.FIT_CENTER);return im;
    }
    View circle(int icon,String description,Runnable action){
        ImageView v=ico(icon,INK);
        surface(v,0xeaffffff,26,1);
        v.setContentDescription(description);pad(v,11,11);
        return tap(v,26,action);
    }
    LinearLayout pill(int icon,String value,int color,int bg,int size,Runnable action){
        LinearLayout l=row();pad(l,14,0);l.setGravity(CENTER);
        if(icon!=0){add(l,ico(icon,color),size+4,size+4);space(l,6);}
        add(l,label(value,size,color,true),AUTO,AUTO);
        surface(l,bg,28,0);
        return tap(l,28,action);
    }
    View toggle(boolean on,boolean dark){
        return new View(this){
            @Override protected void onDraw(Canvas c){
                float w=getWidth(),h=getHeight();
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(on?(dark?0xffc3ffe7:TEAL):0xffc9d5d4);
                c.drawRoundRect(0,0,w,h,h/2,h/2,p);
                p.setColor(on&&dark?TEAL:WHITE);
                c.drawCircle(on?w-h/2:h/2,h/2,h/2-dp(3),p);
            }
        };
    }
    void edge(Window window,View root){
        window.setStatusBarColor(Color.TRANSPARENT);window.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29)window.setNavigationBarContrastEnforced(false);
        if(Build.VERSION.SDK_INT>=30)window.setDecorFitsSystemWindows(false);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root.setOnApplyWindowInsetsListener((v,w)->{
            if(Build.VERSION.SDK_INT>=30){
                Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(i.left,i.top,i.right,i.bottom);
            }else v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());
            return w;
        });
    }
    Dialog modal;
    void close(){if(modal!=null){modal.dismiss();modal=null;}}
    LinearLayout sheet(String title){
        close();
        Dialog dlg=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        modal=dlg;
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(0x5e081e24);root.setOnClickListener(v->dlg.dismiss());
        ScrollView sc=new ScrollView(this);sc.setVerticalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        surface(sc,WHITE,28,0);clip(sc,28);
        LinearLayout body=column();body.setClickable(true);
        body.setPadding(dp(20),dp(14),dp(20),dp(22));
        sc.addView(body,FULL,AUTO);
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(Math.min(getResources().getDisplayMetrics().widthPixels-dp(20),dp(480)),AUTO,BOTTOM|CENTER_HORIZONTAL);
        params.setMargins(0,dp(10),0,dp(10));root.addView(sc,params);
        LinearLayout top=row();flex(top,label(title,21,INK,true),AUTO);
        View x=circle(R.drawable.ic_x,"关闭",dlg::dismiss);surface(x,PALE,22,0);pad(x,9,9);add(top,x,38,38);
        add(body,top,FULL,46);space(body,10);
        Window window=dlg.getWindow();window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setWindowAnimations(android.R.style.Animation_Dialog);
        edge(window,root);
        dlg.setContentView(root);
        dlg.show();window.setLayout(FULL,FULL);
        return body;
    }
    void explain(LinearLayout layout,String text){
        TextView t=label(text,14,SUB,false);t.setLineSpacing(dp(3),1.15f);
        add(layout,t,FULL,AUTO);space(layout,14);
    }
    void primary(LinearLayout group,String name,Runnable action){
        space(group,10);add(group,pill(0,name,WHITE,TEAL,16,action),FULL,52);
    }
    void confirm(String title,String info,String ok,Runnable done){
        LinearLayout body=sheet(title);explain(body,info);
        primary(body,ok,()->{close();done.run();});
    }
    void toast(String message){Toast.makeText(getApplicationContext(),message,Toast.LENGTH_SHORT).show();}
    View background(){
        return new View(this){
            @Override protected void onDraw(Canvas c){
                Paint p=new Paint();float w=getWidth(),h=getHeight();
                p.setShader(new LinearGradient(0,0,0,h,new int[]{0xffe4f4f2,0xfff5f9f8,0xfff3f7f7},new float[]{0,.63f,1},Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,p);
                p.setShader(new RadialGradient(.87f*w,.17f*h,w*.83f,0xc4c7eaf9,0x00c7eaf9,Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,p);
                p.setShader(new RadialGradient(.03f*w,.01f*h,w*.66f,0xedfff5dd,0x00fff5dd,Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,p);
            }
        };
    }
}
