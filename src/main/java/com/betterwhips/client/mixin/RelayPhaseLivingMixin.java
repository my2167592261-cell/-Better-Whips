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

@Mixin(net.minecraft.world.entity.LivingEntity.class)
public abstract class RelayPhaseLivingMixin {
    @Inject(method="addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$effect(net.minecraft.world.effect.MobEffectInstance effect,Entity source,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.separated((Entity)(Object)this,RelayDomain.origin(source)))ci.setReturnValue(false);
    }
    @Inject(method="hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$sight(Entity other,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.separated((Entity)(Object)this,other))ci.setReturnValue(false);
    }
    @Inject(method="canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$attack(net.minecraft.world.entity.LivingEntity other,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.separated((Entity)(Object)this,other))ci.setReturnValue(false);
    }
}
