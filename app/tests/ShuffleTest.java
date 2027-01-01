package app.shijing.wall;
import java.util.*;
import static app.shijing.wall.Shuffle.*;
public final class ShuffleTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        Random rng=new Random(73);
        for(int bits=0;bits<256;bits++){
            Map<String,Integer> all=new LinkedHashMap<>();
            for(int i=0;i<4;i++)all.put(""+i,(bits>>(2*i))&3);
            List<String> list=shared(all);
            String previous="0";
            for(int i=0;i<100;i++){
                String chosen=desktopNext(all,previous,rng);
                List<String> options=collect(all,HOME);
                check(options.isEmpty()?chosen==null:options.contains(chosen)&&(all.get(chosen)&HOME)!=0);
                if(options.size()>1)check(!chosen.equals(previous));
                previous=chosen;
            }
            String last="0";
            for(int i=0;i<100;i++){
                String id=next(all,last,i==0?"1":last,rng);
                check(list.isEmpty()?id==null:all.get(id)==BOTH);
                if(list.size()>1)check(!id.equals(last));
                if(i==0 && list.size()>2)check(!id.equals("1"));
                last=id;
            }
        }
        HomeCycle desktop=new HomeCycle();
        long old=0;
        for(int i=0;i<10000;i++){
            long t=3000L*i;
            long off=desktop.sleep();
            check(off!=0 && !desktop.valid(old) && desktop.sleep()==0);
            check(desktop.wake(t)==off && desktop.valid(off));
            check(desktop.wake(t+60)==0 && desktop.valid(off));
            old=off;
        }
        long recovered=desktop.wake(31000000L);
        check(desktop.valid(recovered)&&!desktop.valid(old));
        desktop.close();check(!desktop.valid(recovered));
        Cycle c=new Cycle(true);
        for(int i=0;i<10000;i++){
            check(c.accept(true)==0);
            long id=c.accept(false);
            check(c.valid(id)&&c.accept(false)==0&&c.valid(id));
            check(c.accept(true)==0&&!c.valid(id));
        }
        c=new Cycle(false);
        check(c.accept(false)==0);
        c.accept(true);long token=c.accept(false);c.close();check(!c.valid(token));
        System.out.println("Passed 25600 home-only, 25600 shared-pool checks and 10000 desktop and 10000 shared sleep/wake cycles.");
    }
}
