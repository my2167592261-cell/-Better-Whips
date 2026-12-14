package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipFirstPersonDepthBuffer;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererWhipDepthMixin {
    @ModifyArg(
            method = "renderLevel",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V"
            ),
            index = 0,
            require = 0
    )
    private int betterWhips$preserveWorldDepthForWhipHand(int mask) {

        return WhipFirstPersonDepthBuffer.prepareClearMask(mask);
    }

    @Inject(method = "renderLevel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderItemInHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/Camera;F)V"), require = 0)
    private void betterWhips$copyWorldDepthToHandTarget(CallbackInfo ci) {
        WhipFirstPersonDepthBuffer.beforeRenderHand();
    }
}
