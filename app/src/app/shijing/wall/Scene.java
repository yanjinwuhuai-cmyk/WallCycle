package app.shijing.wall;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.*;
import android.view.*;
import java.text.*;
import java.util.*;

final class Scene extends ImageView {
    private final int type;
    private final String id;
    private final boolean large;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean loaded=false;
    private final Runnable tick=()->{invalidate();schedule();};
    private void schedule(){ postDelayed(tick,60100-(System.currentTimeMillis()%60000)); }
    Scene(Context c,String key,int type,boolean full){
        super(c);
        this.id=key;
        this.type=type;
        large=full;
        setScaleType(ScaleType.CENTER_CROP);
        setBackgroundColor(0xffbadedc);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(type>0)schedule();
        if(loaded)return;
        Bitmap cached=Library.CACHE.get(id);
        if(cached!=null){setImageBitmap(cached);if(!large){loaded=true;return;}}
        Context ctx=getContext().getApplicationContext();
        Library.THUMBS.execute(()->{
            try{
                Bitmap b=large?null:Library.CACHE.get(id);
                if(b==null){
                    b=Library.image(ctx,id,large?1280:460);
                    if(!large)Library.CACHE.put(id,b);
                }
                final Bitmap bmp=b;
                post(()->{if(isAttachedToWindow()){setImageBitmap(bmp);loaded=true;}});
            }catch(Exception|OutOfMemoryError ignored){}
        });
    }
    @Override protected void onDetachedFromWindow(){removeCallbacks(tick);super.onDetachedFromWindow();}
    private void box(Canvas c,float x,float y,float w,float h,float r,int color){
        p.setColor(color);c.drawRoundRect(x,y,x+w,y+h,r,r,p);
    }
    private void dot(Canvas c,float x,float y,float radius,int color){
        p.setColor(color);c.drawCircle(x,y,radius,p);
    }
    private void icon(Canvas c,int res,float x,float y,int size){
        Drawable d=getContext().getDrawable(res);
        d.setBounds((int)x,(int)y,(int)x+size,(int)y+size);d.draw(c);
    }
    private void text(Canvas c,String t,float x,float y,float size,boolean middle){
        p.setTextAlign(middle?Paint.Align.CENTER:Paint.Align.LEFT);
        p.setColor(Color.WHITE);p.setTextSize(size);p.setLetterSpacing(size>=20?-0.035f:0);
        p.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));
        p.setShadowLayer(5,0,1,0x4420303a);c.drawText(t,x,y,p);p.clearShadowLayer();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        if(type==0)return;
        c.save();
        float scale=getWidth()/160f, h=getHeight()/scale;
        c.scale(scale,scale);
        p.setShader(new LinearGradient(0,0,0,h,new int[]{0x35002031,0x00001022,0x00001022,0x49051522},new float[]{0,.3f,.62f,1},Shader.TileMode.CLAMP));
        p.setColor(Color.WHITE);
        c.drawRect(0,0,160,h,p);
        p.setShader(null);
        Date now=new Date();
        String clock=new SimpleDateFormat("HH:mm",Locale.CHINA).format(now);
        String date=new SimpleDateFormat("M月d日  EEEE",Locale.CHINA).format(now);
        if(type==Shuffle.LOCK){
            text(c,clock,80,h*.225f,36,true);
            text(c,date,80,h*.225f+14,8.4f,true);
            dot(c,24,h-29,10,0x4d102532);dot(c,136,h-29,10,0x4d102532);
            icon(c,R.drawable.ic_flash,19,h-34,10);icon(c,R.drawable.ic_camera,130,h-35,12);
        }else{
            text(c,clock,16,h*.19f,22,false);
            text(c,date,17,h*.19f+12,7.5f,false);
            dot(c,133,h*.17f,7,0xffffd173);
            dot(c,125,h*.17f+3,5,Color.WHITE);dot(c,130,h*.17f+5,4,Color.WHITE);dot(c,120,h*.17f+6,3,Color.WHITE);
            box(c,120,h*.17f+5,11,4,2,Color.WHITE);
            for(int row=0;row<2;row++){
                int[] colors={0xff6eb1ff,0xfff7fbff,0xffff8a79,0xfff9bf50,0xff48ce8d,0xff5399ff,0xff42cbad,0xff34425b};
                float y=h-(row==0?83:39);
                if(row==1)box(c,9,y-5,142,30,10,0x65ffffff);
                for(int i=0;i<4;i++){
                    int index=4*row+i;float x=17+i*35.5f;
                    box(c,x,y,20,20,5.7f,colors[index]);
                    c.save();c.translate(x,y);
                    switch(index){
                        case 0:dot(c,13,7,3,0xffffde71);box(c,4,9,12,5,2.5f,Color.WHITE);dot(c,9,9,3,Color.WHITE);break;
                        case 1:
                            for(int a=0;a<8;a++){
                                dot(c,10,6,2.5f,Color.HSVToColor(new float[]{a*45,.68f,.95f}));c.rotate(45,10,10);
                            }
                            break;
                        case 2:dot(c,8,13,3,Color.WHITE);box(c,10,5,1.4f,8,0,Color.WHITE);box(c,10,5,5,3,1,Color.WHITE);break;
                        case 3:icon(c,R.drawable.ic_folder,4,4,12);break;
                        case 4:
                            c.rotate(-44,10,10);
                            box(c,7,4,3,12,1,Color.WHITE);box(c,8,4,5,3,1,Color.WHITE);box(c,8,13,5,3,1,Color.WHITE);break;
                        case 5:dot(c,10,10,6,0xaaeffbff);c.rotate(32,10,10);box(c,9,4,2,12,1,0xff1369cc);break;
                        case 6:box(c,4,5,12,9,4,Color.WHITE);dot(c,7,14,1.5f,Color.WHITE);break;
                        case 7:icon(c,R.drawable.ic_camera,3,3,14);break;
                    }
                    c.restore();
                }
            }
            dot(c,76,h-52,1.4f,Color.WHITE);dot(c,82,h-52,1.4f,0x88ffffff);
        }
        box(c,56,h-6,48,1.9f,1,0xccffffff);
        c.restore();
    }
}
