package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.level.gameevent.*;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.Vec3;

@Mixin(VibrationSystem.Listener.class)
public abstract class RelayPhaseVibrationMixin {
    @Inject(method="forceScheduleVibration(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/gameevent/GameEvent;Lnet/minecraft/world/level/gameevent/GameEvent$Context;Lnet/minecraft/world/phys/Vec3;)V",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$direct(ServerLevel level,GameEvent event,GameEvent.Context context,Vec3 pos,CallbackInfo ci){
        if(!RelayDomain.receives(level,((GameEventListener)this).getListenerSource(),context.sourceEntity()))ci.cancel();
    }
}
