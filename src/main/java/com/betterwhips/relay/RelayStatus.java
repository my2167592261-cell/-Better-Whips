package com.betterwhips.relay;

import com.betterwhips.registry.ModEffects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.player.Player;
import static com.betterwhips.relay.RelayNet.*;

final class RelayStatus {
    private static final String KEY="better_whips:relay_timers";
    private static final String[] SKILL={"","obliterate","indestructible","death_realm"};
    static long now(ServerPlayer p){return p.serverLevel().getServer().overworld().getGameTime();}
    private static CompoundTag timers(ServerPlayer p,boolean create){
        var data=p.getPersistentData();
        if(!data.contains(Player.PERSISTED_NBT_TAG)){
            if(!create)return null;
            data.put(Player.PERSISTED_NBT_TAG,new CompoundTag());
        }
        var persistent=data.getCompound(Player.PERSISTED_NBT_TAG);
        if(!persistent.contains(KEY)){
            if(!create)return null;
            persistent.put(KEY,new CompoundTag());
        }
        return persistent.getCompound(KEY);
    }
    static int remain(ServerPlayer p,int skill){
        var tag=timers(p,false);
        return tag==null?0:(int)Math.max(0,tag.getLong(SKILL[skill])-now(p));
    }
    static void start(ServerPlayer p,int skill,int ticks){
        timers(p,true).putLong(SKILL[skill],now(p)+ticks);
        show(p,skill, ticks);
    }
    static void tick(ServerPlayer p){
        var tags=timers(p,false);
        if(tags==null||tags.isEmpty()||!p.isAlive())return;
        for(int i=Q;i<=R;i++){
            if(!tags.contains(SKILL[i]))continue;
            int left=remain(p,i);
            if(left==0)tags.remove(SKILL[i]);
            show(p,i,left);
        }
    }
    private static void show(ServerPlayer p,int skill,int duration){
        mark(p,switch(skill){
            case Q->ModEffects.OBLITERATE.get();
            case W->ModEffects.INDESTRUCTIBLE.get();
            case R->ModEffects.DEATH_REALM.get();
            default->throw new IllegalArgumentException();
        },duration);
    }
    static void mark(ServerPlayer p,MobEffect effect,int ticks){
        var old=p.getEffect(effect);
        if(old!=null){
            if(ticks!=0&&old.isInfiniteDuration()==(ticks==-1)&&Math.abs(old.getDuration()-ticks)<=2)return;
            p.removeEffect(effect);
        }
        if(ticks!=0&&p.isAlive())p.addEffect(new MobEffectInstance(effect,ticks,0,false,false,true));
    }
}
