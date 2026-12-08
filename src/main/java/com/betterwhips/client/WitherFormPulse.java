package com.betterwhips.client;

import com.betterwhips.item.WitherWhipItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import java.util.*;

/** The phase change travels along the authored chain, rather than changing all bones at once. */
final class WitherFormPulse {
    static final double SPEED = 20.0; // Vanilla vibration speed: one block per tick at 20 TPS; wall clock interpolation
    private static final Map<UUID, Transition> TRANSITIONS = new HashMap<>();
    private static final ThreadLocal<Pass> PASS = new ThreadLocal<>();
    private record Transition(LivingEntity holder,boolean blue,long startNanos){}
    record Frame(boolean target,int changed) {
        boolean blue(int index){return index<changed?target:!target;}
        boolean has(boolean blue){return changed==0?blue!=target:changed==WitherWhipGeometry.SEGMENT_COUNT?blue==target:true;}
    }
    private record Pass(Frame frame,boolean blue){}
    private WitherFormPulse(){}
    static Frame sample(LivingEntity holder){
        if(!(holder instanceof Player p))return new Frame(false,WitherWhipGeometry.SEGMENT_COUNT);
        boolean target=WitherWhipItem.blueForm(p);
        long now=System.nanoTime();
        Transition t=TRANSITIONS.get(p.getUUID());
        if(t==null||t.holder!=holder){
            t=new Transition(holder,target,target?now:now-1_000_000_000L);
            TRANSITIONS.put(p.getUUID(),t);
        } else if(t.blue!=target){
            t=new Transition(holder,target,now);
            TRANSITIONS.put(p.getUUID(),t);
        }
        double distance=Math.max(0,(now-t.startNanos)*1e-9)*SPEED;
        int changed=0;double along=0;
        for(float len:WitherWhipGeometry.REST_LENGTHS){if(distance<along+len*.5)break;changed++;along+=len;}
        return new Frame(target,changed);
    }
    static void render(Frame frame,boolean blue,Runnable draw){
        if(!frame.has(blue))return;
        Pass old=PASS.get();PASS.set(new Pass(frame,blue));
        try{draw.run();}finally{if(old==null)PASS.remove();else PASS.set(old);}
    }
    static boolean visible(int segment){Pass p=PASS.get();return p==null||p.frame.blue(segment)==p.blue;}
    static Boolean modelOverride(){Pass p=PASS.get();return p==null?null:p.blue;}
    static void clear(){TRANSITIONS.clear();PASS.remove();}
}
