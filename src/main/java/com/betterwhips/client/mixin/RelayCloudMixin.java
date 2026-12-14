package com.betterwhips.client.mixin;

import com.betterwhips.client.RelayTerrain;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class RelayCloudMixin {
    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true, require = 0)
    private void betterWhips$clouds(CallbackInfo ci) {
        if (RelayTerrain.replacesSky()) ci.cancel();
    }
}
