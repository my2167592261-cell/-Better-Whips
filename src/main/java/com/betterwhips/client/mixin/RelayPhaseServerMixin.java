package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.protocol.game.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.server.level.ServerLevel.class)
public abstract class RelayPhaseServerMixin {
    @WrapMethod(method="tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V")
    private void relay$tick(Entity entity,Operation<Void> original){
        RelayDomain.scoped(entity,()->original.call(entity));
    }
    @WrapMethod(method="gameEvent(Lnet/minecraft/world/level/gameevent/GameEvent;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/level/gameevent/GameEvent$Context;)V")
    private void relay$vibration(net.minecraft.world.level.gameevent.GameEvent event,net.minecraft.world.phys.Vec3 pos,net.minecraft.world.level.gameevent.GameEvent.Context context,Operation<Void> original){
        RelayDomain.scoped(context.sourceEntity(),()->original.call(event,pos,context));
    }
}
