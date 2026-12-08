package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.betterwhips.castlevania.CastlevaniaWhipMotion;
import com.betterwhips.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import java.util.*;

final class CastlevaniaFreeWind extends AbstractTickableSoundInstance {
    private static final Map<Integer,CastlevaniaFreeWind> SOUNDS=new HashMap<>();
    private final CastlevaniaWhipKind kind;
    private float targetVolume,targetPitch;

    private CastlevaniaFreeWind(CastlevaniaWhipKind kind,Vec3 position,double speed){
        super(ModSounds.CASTLEVANIA_FREE_WIND.get(),SoundSource.PLAYERS,RandomSource.create());
        this.kind=kind;
        looping=true;
        delay=0;
        setMotion(position,speed);
        volume=Math.min(.04F,targetVolume);
        pitch=targetPitch;
    }
    private void setMotion(Vec3 position,double speed){
        x=position.x;y=position.y;z=position.z;
        double t=Math.max(0,Math.min(1,(speed-CastlevaniaWhipKind.FREE_MIN_SPEED)/80));
        targetVolume=(float)(.035+.765*Math.pow(t,.85));
        targetPitch=(float)((kind.soft?1.04:kind==CastlevaniaWhipKind.CHAIN?.94:.83)*(.90+.32*t));
    }
    @Override public void tick(){
        volume+=(targetVolume-volume)*.45F;
        pitch+=(targetPitch-pitch)*.35F;
    }
    private static void remove(int id){
        CastlevaniaFreeWind sound=SOUNDS.remove(id);
        if(sound!=null){sound.stop();Minecraft.getInstance().getSoundManager().stop(sound);}
    }
    static void clear(){for(int id:new ArrayList<>(SOUNDS.keySet()))remove(id);}
    static void retain(Set<Integer> seen){for(int id:new ArrayList<>(SOUNDS.keySet()))if(!seen.contains(id))remove(id);}
    static void update(int id,CastlevaniaWhipKind kind,CastlevaniaWhipMotion.State motion,boolean free){
        var frames=motion.frames();
        if(!free||!motion.continuousFrames()||frames==null||frames.length<2){remove(id);return;}
        int n=frames.length-1;
        Vec3[] latest=frames[n].points();
        int last=latest.length-1;
        double speed=0;
        Vec3 position=latest[last];
        int lo=Math.max(0,n-Math.max(1,n/3));
        Vec3[] previous=frames[lo].points();
        double rate=20.0*n/(n-lo);
        for(int i=Math.max(1,last/2);i<=last;i++){
            double v=latest[i].distanceTo(previous[i])*rate;
            if(Double.isFinite(v)&&v>speed){speed=v;position=latest[i];}
        }
        if(speed<CastlevaniaWhipKind.FREE_MIN_SPEED){remove(id);return;}
        CastlevaniaFreeWind sound=SOUNDS.get(id);
        if(sound!=null&&sound.kind!=kind){remove(id);sound=null;}
        if(sound==null){
            sound=new CastlevaniaFreeWind(kind,position,speed);
            SOUNDS.put(id,sound);
            Minecraft.getInstance().getSoundManager().play(sound);
        }else sound.setMotion(position,speed);
    }
}
