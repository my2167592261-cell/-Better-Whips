package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(Entity.class)
public abstract class RelayPhaseCollisionMixin {
    @Inject(method="canCollideWith(Lnet/minecraft/world/entity/Entity;)Z",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$solid(Entity other,CallbackInfoReturnable<Boolean> ci){
        if(RelayDomain.separated((Entity)(Object)this,other))ci.setReturnValue(false);
    }
}
