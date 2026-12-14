package com.betterwhips.client.mixin;

import com.betterwhips.relay.RelayDomain;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.LightLayer;
import net.minecraft.core.BlockPos;

@Mixin(LevelLightEngine.class)
public abstract class RelayPhaseLightMixin {
    @Inject(method="getRawBrightness(Lnet/minecraft/core/BlockPos;I)I",at=@At("HEAD"),cancellable=true,require=1)
    private void relay$blockLight(BlockPos pos,int darken,CallbackInfoReturnable<Integer> ci){
        if(RelayDomain.protectedWorld())ci.setReturnValue(((LevelLightEngine)(Object)this).getLayerListener(LightLayer.BLOCK).getLightValue(pos));
    }
}
