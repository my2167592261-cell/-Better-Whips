package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

@Mixin(TargetingConditions.class)
public abstract class RelayPhaseTargetMixin {
    @Inject(method="test(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$target(LivingEntity observer,LivingEntity other,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.separated(RelayDomain.origin(observer),other))ci.setReturnValue(false);
    }
}
