package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayTribute;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class RelayMagicLivingMixin {
    @WrapOperation(method="actuallyHurt",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/LivingEntity;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"))
    private float betterWhips$magicLiving(LivingEntity self,DamageSource source,float incoming,Operation<Float> call){
        return RelayTribute.magic(self,source,incoming,call.call(self,source,incoming));
    }
}
