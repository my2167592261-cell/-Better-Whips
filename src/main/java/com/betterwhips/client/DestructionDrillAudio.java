package com.betterwhips.client;

import com.betterwhips.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Audio follows the authoritative mining session; no physics or rendering writes. */
final class DestructionDrillAudio {
    private static final Map<Integer, Session> ACTIVE = new HashMap<>();
    // Item 23 is 0.763 s. Start the loop at 0.75 s, overlapping its quiet tail.
    private static final int START_TICKS = 15;
    private DestructionDrillAudio() {}
    private static final class DrillSound extends AbstractTickableSoundInstance {
        DrillSound(boolean loop,Vec3 position) {
            super(loop?ModSounds.DESTRUCTION_DRILL_LOOP.get():ModSounds.DESTRUCTION_DRILL_START.get(),SoundSource.PLAYERS,RandomSource.create());
            looping=loop;delay=0;volume=1f;pitch=1f;move(position);
        }
        void move(Vec3 p){x=p.x;y=p.y;z=p.z;}
        @Override public void tick(){}
        void cancel(){stop();Minecraft.getInstance().getSoundManager().stop(this);}
    }
    private static final class Session {
        final long started; final DrillSound startup; DrillSound loop; Vec3 tip;
        Session(Vec3 tip,long now){this.tip=tip;started=now;startup=new DrillSound(false,tip);play(startup);}
        void move(Vec3 p){tip=p;startup.move(p);if(loop!=null)loop.move(p);}
        void tick(long now){if(loop==null&&now-started>=START_TICKS){loop=new DrillSound(true,tip);play(loop);}}
        void cancel(){startup.cancel();if(loop!=null)loop.cancel();}
    }
    private static void play(DrillSound sound){Minecraft.getInstance().getSoundManager().play(sound);}
    static void update(int owner,Vec3 tip){
        var level=Minecraft.getInstance().level;if(level==null)return;
        Session s=ACTIVE.get(owner);
        if(s==null)ACTIVE.put(owner,new Session(tip,level.getGameTime()));else s.move(tip);
    }
    static void tick(){var level=Minecraft.getInstance().level;if(level==null){clear();return;}long now=level.getGameTime();for(Session s:ACTIVE.values())s.tick(now);}
    static void remove(int owner){Session s=ACTIVE.remove(owner);if(s!=null)s.cancel();}
    static void retain(Set<Integer> seen){for(int id:new ArrayList<>(ACTIVE.keySet()))if(!seen.contains(id))remove(id);}
    static void clear(){for(int id:new ArrayList<>(ACTIVE.keySet()))remove(id);}
}
