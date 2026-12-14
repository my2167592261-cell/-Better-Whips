package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.server.level.ServerPlayer;

@Mixin(targets="net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class RelayPhaseTrackingMixin {
    @WrapOperation(method="updatePlayer(Lnet/minecraft/server/level/ServerPlayer;)V",require=1,
        at=@At(value="INVOKE",target="Lnet/minecraft/world/entity/Entity;broadcastToPlayer(Lnet/minecraft/server/level/ServerPlayer;)Z"))
    private boolean relay$visible(Entity actor,ServerPlayer viewer,Operation<Boolean> original){
        return !RelayDomain.separated(actor,viewer)&&original.call(actor,viewer);
    }
}
