package com.betterwhips.client;

import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.registry.ModItems;
import com.betterwhips.sculk.SculkWhipSolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Client-only audio, driven by material motion, never by attack or rendering. */
final class SculkTentacleAudio {
    private static final Map<Integer, Movement> ACTIVE=new HashMap<>();
    private static final double EPS=1e-6;
    private static final class Movement extends AbstractTickableSoundInstance {
        final int direction; final InteractionHand hand; final Player owner; long seen;
        Movement(Player owner,InteractionHand hand,int direction,Vec3 at,long now){
            super(direction>0?SoundEvents.WARDEN_EMERGE:SoundEvents.WARDEN_DIG,SoundSource.PLAYERS,RandomSource.create());
            this.owner=owner;this.hand=hand;this.direction=direction;looping=true;delay=0;volume=1;pitch=1;move(at,now);
        }
        void move(Vec3 at,long now){x=at.x;y=at.y;z=at.z;seen=now;}
        @Override public void tick(){}
        void cancel(){stop();Minecraft.getInstance().getSoundManager().stop(this);}
    }
    static int direction(double before,double after){
        if(after>=SculkWhipSolver.LENGTH-EPS&&after>before)return 0;
        if(after<=EPS&&after<before)return 0;
        return after-before>EPS?1:before-after>EPS?-1:0;
    }
    static void update(int id,InteractionHand hand,double before,double after,Vec3 at,long now){
        var level=Minecraft.getInstance().level;
        int direction=direction(before,after);
        if(direction==0||level==null||!(level.getEntity(id) instanceof Player owner)||!valid(owner,hand)){remove(id);return;}
        Movement old=ACTIVE.get(id);
        if(old!=null&&(old.direction!=direction||old.hand!=hand||old.owner!=owner)){remove(id);old=null;}
        if(old==null){old=new Movement(owner,hand,direction,at,now);ACTIVE.put(id,old);Minecraft.getInstance().getSoundManager().play(old);}
        else old.move(at,now);
    }
    private static boolean valid(Player p,InteractionHand hand){return p.isAlive()&&!p.isSpectator()&&!p.isSleeping()&&WhipHandUtil.usableHand(p,ModItems.SCULK_WHIP.get())==hand;}
    static void tick(long now){var level=Minecraft.getInstance().level;for(int id:new ArrayList<>(ACTIVE.keySet())){Movement s=ACTIVE.get(id);if(level==null||level.getEntity(id)!=s.owner||!valid(s.owner,s.hand)||now-s.seen>3||now<s.seen)remove(id);}}
    static void remove(int id){Movement s=ACTIVE.remove(id);if(s!=null)s.cancel();}
    static void clear(){for(int id:new ArrayList<>(ACTIVE.keySet()))remove(id);}
}
