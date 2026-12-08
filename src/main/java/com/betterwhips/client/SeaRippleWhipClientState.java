package com.betterwhips.client;

import com.betterwhips.network.SeaRippleWhipNetwork;
import com.betterwhips.item.WhipHandUtil;
import com.betterwhips.network.SeaRippleWhipNetwork.Snapshot;
import com.betterwhips.physics.SeaRippleWhipMotion;
import com.betterwhips.physics.SeaRippleWhipMotion.Stroke;
import com.betterwhips.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import java.util.*;

public final class SeaRippleWhipClientState {
    private static final Map<UUID,TimedState> STATES=new HashMap<>();
    private static ClientLevel world;
    private static Pending pending;
    private static long sequence;
    private static long inputTick=-1,localAttackReady,localBladeReady;
    private static int inputMask;
    private SeaRippleWhipClientState() {}
    public static void clear() {
        STATES.clear();pending=null;world=null;inputTick=-1;inputMask=0;localAttackReady=localBladeReady=0;
    }
    static void tick() {
        ClientLevel level=Minecraft.getInstance().level;
        if(level!=world){clear();world=level;}
        if(level==null)return;
        STATES.entrySet().removeIf(e->level.getGameTime()-e.getValue().received>200);
        Player p=Minecraft.getInstance().player;
        if(p==null || WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get())==null)pending=null;
        if(pending!=null && (level.getGameTime()-pending.sent>110 || p==null
                || WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get())!=pending.hand))pending=null;
    }
    public static void receive(Snapshot payload) {
        ClientLevel level=Minecraft.getInstance().level;
        if(level==null || !level.dimension().location().equals(payload.dimension()))return;
        if(level!=world){clear();world=level;}
        TimedState old=STATES.get(payload.uuid());
        if(old!=null && old.packet.serverTick()>payload.serverTick())return;
        long now=level.getGameTime();
        STATES.put(payload.uuid(),new TimedState(payload,now));
        Player p=Minecraft.getInstance().player;
        if(p!=null && p.getUUID().equals(payload.uuid())) {
            // Snapshot clock is authoritative for both cooldown and stroke;
            // no speculative swing, no second client-side cooldown gate.
            localAttackReady=now+Math.max(0,payload.nextAttack()-payload.serverTick());
            localBladeReady=now+Math.max(0,payload.bladeReady()-payload.serverTick());
            if(pending!=null && pending.sequence==payload.resolvedRequest()){
                if(payload.accepted() && WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get())==pending.hand)
                    WhipHandUtil.consumeAttackCooldown(p,pending.hand,(int)Math.max(1,localAttackReady-now));
                pending=null;
            }
        }
    }
    static double clock(Player player,float partial) {
        TimedState state=STATES.get(player.getUUID());
        return state==null?player.level().getGameTime()+partial:
            state.packet.serverTick()+(player.level().getGameTime()-state.received)+partial;
    }
    static Stroke stroke(Player player,HumanoidArm arm) {
        int armSign=arm==HumanoidArm.RIGHT?1:-1;
        TimedState state=STATES.get(player.getUUID());
        if(state!=null && state.packet.stroke().handSign()==armSign
                && clock(player,0)-state.packet.stroke().startTick()<=state.packet.stroke().duration()+1)return state.packet.stroke();
        return Stroke.idle(player.position(),player.getLookAngle(),armSign,(long)clock(player,0));
    }
    static double age(Player player,Stroke stroke,float partial) {
        return clock(player,partial)-stroke.startTick();
    }
    static long empoweredRemaining(Player player) {
        TimedState state=STATES.get(player.getUUID());
        return state==null?0:Math.max(0,state.packet.empoweredUntil()-(long)clock(player,0));
    }
    static long bladeRemaining(Player player) {
        return Math.max(0,localBladeReady-player.level().getGameTime());
    }
    static boolean input(int action,InteractionHand hand,boolean explicitClick) {
        Minecraft mc=Minecraft.getInstance();Player p=mc.player;
        if(p==null || mc.level==null || mc.screen!=null || mc.isPaused() || !p.isAlive() || p.isSpectator()
                || p.isSleeping() || p.isUsingItem() || hand==null
                || WhipHandUtil.usableHand(p,ModItems.UNTAMED_SEA_WHIP.get())!=hand)return false;
        if(world!=mc.level){clear();world=mc.level;}
        long tick=mc.level.getGameTime();if(inputTick!=tick){inputTick=tick;inputMask=0;}
        int bit=1<<action;if((inputMask&bit)!=0 || pending!=null)return false;
        if(!explicitClick && tick+2<localAttackReady || action==SeaRippleWhipNetwork.BLADE && tick<localBladeReady)return false;
        inputMask|=bit;
        pending=new Pending(++sequence,tick,hand);
        SeaRippleWhipNetwork.request(action,sequence);
        return true;
    }
    private record TimedState(Snapshot packet,long received) {}
    private record Pending(long sequence,long sent,InteractionHand hand) {}
}
