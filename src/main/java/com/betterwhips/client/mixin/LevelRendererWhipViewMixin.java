package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipWorldRenderSpace;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererWhipViewMixin {
    @Inject(method = "renderEntity", at = @At("HEAD"), require = 1)
    private void betterWhips$beginEntityView(Entity entity, double cameraX, double cameraY, double cameraZ,
                                            float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (entity instanceof Player player) {
            WhipWorldRenderSpace.beginEntity(player, cameraX, cameraY, cameraZ, pose);
        }
    }

    @Inject(method = "renderEntity", at = @At("RETURN"), require = 1)
    private void betterWhips$endEntityView(Entity entity, double cameraX, double cameraY, double cameraZ,
                                          float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        if (entity instanceof Player) {
            WhipWorldRenderSpace.endEntity();
        }
    }
}
