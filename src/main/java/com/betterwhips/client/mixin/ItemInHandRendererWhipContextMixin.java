package com.betterwhips.client.mixin;

import com.betterwhips.client.TerrariaWhipClient;
import com.betterwhips.client.WhipRenderContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererWhipContextMixin {

    @WrapMethod(method="renderHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;Lnet/minecraft/client/player/LocalPlayer;I)V")
    private void betterWhips$handsPass(float partialTick, PoseStack poseStack, MultiBufferSource.BufferSource buffers,
                                      LocalPlayer player, int light, Operation<Void> original) {
        try(var scope=WhipRenderContext.handPass()){
            if(com.betterwhips.client.RelayHands.takeOver(player,partialTick,poseStack,buffers,light))return;
            original.call(partialTick,poseStack,buffers,player,light);
        }
    }

    @WrapMethod(method="renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    private void betterWhips$firstPersonScope(AbstractClientPlayer player, float partialTick, float pitch,
            InteractionHand hand, float swingProgress, ItemStack stack, float equipProgress,
            PoseStack poseStack, MultiBufferSource buffers, int light, Operation<Void> original) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        try (var scope = WhipRenderContext.hand(player, arm, true)) {
            boolean dark = TerrariaWhipClient.isDarkHarvestActive(player, hand);
            if (dark) poseStack.pushPose();
            try {
                if (dark) TerrariaWhipClient.applyDarkHarvestFirstPersonPose(player, hand, partialTick, poseStack);
                original.call(player, partialTick, pitch, hand, swingProgress, stack, equipProgress, poseStack, buffers, light);
            } finally { if (dark) poseStack.popPose(); }
        }
    }
}
