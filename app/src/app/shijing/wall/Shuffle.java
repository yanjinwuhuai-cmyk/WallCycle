package app.shijing.wall;

import java.util.*;

final class Shuffle {
    static final int HOME=1, LOCK=2, BOTH=3;
    static List<String> collect(Map<String,Integer> all,int side){
        List<String> result=new ArrayList<>();
        for(Map.Entry<String,Integer> e:all.entrySet()) if((side & e.getValue())!=0)result.add(e.getKey());
        return result;
    }
    static List<String> shared(Map<String,Integer> all){
        List<String> result=new ArrayList<>();
        for(Map.Entry<String,Integer> e:all.entrySet())if(e.getValue()==BOTH)result.add(e.getKey());
        return result;
    }
    static List<String> eligible(Map<String,Integer> all,boolean desktop){
        return desktop?collect(all,HOME):shared(all);
    }
    static String desktopNext(Map<String,Integer> all,String last,Random rng){
        List<String> choices=eligible(all,true);
        if(choices.size()>1)choices.remove(last);
        return choices.isEmpty()?null:choices.get(rng.nextInt(choices.size()));
    }
    static String next(Map<String,Integer> all,String lock,String home,Random rng){
        List<String> pool=shared(all);
        if(pool.size()>1)pool.remove(lock);
        if(pool.size()>1)pool.remove(home);
        return pool.isEmpty()?null:pool.get(rng.nextInt(pool.size()));
    }
    // Desktop work may finish while the lock screen is showing. Wake validates
    // the same token, never a second draw. A missed OFF gets one recovery token.
    static final class HomeCycle {
        private volatile long generation;
        private boolean sleeping;
        private long lastWake=-10000;
        long sleep(){
            if(sleeping)return 0;
            sleeping=true;
            return ++generation;
        }
        long wake(long now){
            if(!sleeping){
                if(now-lastWake<1500)return 0;
                generation++;
            }
            sleeping=false;
            lastWake=now;
            return generation;
        }
        boolean sleeping(){return sleeping;}
        boolean valid(long token){return token!=0 && generation==token;}
        void close(){generation++;}
    }
    // Each interactive -> asleep edge gets exactly one token. Waking cancels queued work.
    static final class Cycle {
        private volatile long generation;
        private boolean awake;
        Cycle(boolean interactive){awake=interactive;}
        long accept(boolean interactive){
            if(interactive==awake)return 0;
            awake=interactive;
            generation++;
            return awake?0:generation;
        }
        boolean valid(long token){return token!=0 && generation==token;}
        void close(){ generation++; }
    }
}
