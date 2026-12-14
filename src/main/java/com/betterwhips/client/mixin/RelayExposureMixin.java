package com.betterwhips.client.mixin;

import com.betterwhips.client.RelayExposure;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class RelayExposureMixin {
    @Inject(method="renderLevel",at=@At("RETURN"),require=1)
    private void relay$exposure(float partial,long endTime,PoseStack pose,CallbackInfo ci){
        RelayExposure.render(partial);
    }
}
