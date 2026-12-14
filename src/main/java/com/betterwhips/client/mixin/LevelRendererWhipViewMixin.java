package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipWorldRenderSpace;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererWhipViewMixin {
    @WrapMethod(method="renderEntity(Lnet/minecraft/world/entity/Entity;DDDFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;)V")
    private void betterWhips$entityView(Entity entity, double cameraX, double cameraY, double cameraZ,
                                      float partialTick, PoseStack pose, MultiBufferSource buffers, Operation<Void> original) {
        WhipWorldRenderSpace.beginEntity(entity instanceof Player player ? player : null, cameraX, cameraY, cameraZ, pose);
        try { original.call(entity, cameraX, cameraY, cameraZ, partialTick, pose, buffers); }
        finally { WhipWorldRenderSpace.endEntity(); }
    }
}
