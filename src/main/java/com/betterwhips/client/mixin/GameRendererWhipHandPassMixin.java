package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipRenderContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GameRenderer.class)
public abstract class GameRendererWhipHandPassMixin {
    @WrapMethod(method="renderItemInHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;F)V")
    private void betterWhips$handPass(PoseStack pose, Camera camera, float partial, Operation<Void> original) {
        try (var scope = WhipRenderContext.handPass()) {
            original.call(pose, camera, partial);
        }
    }
}
