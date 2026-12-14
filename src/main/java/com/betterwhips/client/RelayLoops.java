package com.betterwhips.client;

import com.betterwhips.relay.RelayCombat;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

final class RelayLoops extends AbstractTickableSoundInstance {
    private record Key(int actor,String layer){}
    private static final Map<Key,RelayLoops> live=new HashMap<>();
    private final Entity actor;
    private boolean wanted;
    private final float gain;
    private RelayLoops(Entity actor,String layer,float gain,boolean ambience){
        super(RelayCombat.audio(layer),SoundSource.PLAYERS,SoundInstance.createUnseededRandom());
        this.actor=actor;this.gain=gain;
        looping=true;relative=ambience;
        if(ambience)attenuation=SoundInstance.Attenuation.NONE;
        volume=.01f;wanted=true;tick();
    }
    @Override public void tick(){
        if(actor.isRemoved()||actor.level()!=Minecraft.getInstance().level){stop();return;}
        if(!relative){x=actor.getX();y=actor.getY()+.8;z=actor.getZ();}
        volume=Math.min(gain,volume+gain*.25f);
    }
    static void clear(){
        for(var sound:live.values())sound.stop();
        live.clear();
    }
    private static void ensure(Entity actor,String layer,float gain,boolean ambience){
        var key=new Key(actor.getId(),layer);
        var old=live.get(key);
        var manager=Minecraft.getInstance().getSoundManager();
        if(old!=null){
            if(old.actor==actor&&!old.isStopped()&&manager.isActive(old)){old.wanted=true;return;}
            old.stop();live.remove(key);
        }
        if(Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.PLAYERS)<=0||
           Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER)<=0)return;
        var sound=new RelayLoops(actor,layer,gain,ambience);
        live.put(key,sound);manager.play(sound);
    }
    static void sync(){
        var me=Minecraft.getInstance().player;
        if(me==null){clear();return;}
        for(var sound:live.values())sound.wanted=false;
        for(var entry:RelayClient.actors.entrySet()){
            var state=entry.getValue();
            var f=state.realm;
            if(f!=null&&(f.owner()==me.getId()||f.target()==me.getId()))
                ensure(me,f.owner()==me.getId()?"realm_self":"realm_target",.34f,true);
            if(state.darkness==null&&state.barrier==null)continue;
            var actor=RelayClient.world.getEntity(entry.getKey());
            if(actor==null||!actor.isAlive()||actor.distanceToSqr(me)>256||RelayClient.hidden(actor))continue;
            if(state.darkness!=null)ensure(actor,"dark_loop",.36f,false);
            if(state.barrier!=null)ensure(actor,"shield_loop",.32f,false);
        }
        live.values().removeIf(sound->{if(sound.wanted)return false;sound.stop();return true;});
    }
}
