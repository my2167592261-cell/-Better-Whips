package com.betterwhips.client.mixin;

import com.betterwhips.client.TerrariaWhipClient;
import com.betterwhips.client.WhipRenderContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerWhipContextMixin {
    @WrapMethod(method="renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V")
    private void betterWhips$thirdPersonScope(LivingEntity holder, ItemStack stack, ItemDisplayContext display,
            HumanoidArm arm, PoseStack pose, MultiBufferSource buffers, int light, Operation<Void> original) {
        if (com.betterwhips.client.RelayHands.layer(holder,arm,pose,buffers)) return;
        try (var scope = WhipRenderContext.hand(holder, arm, false)) {
            original.call(holder, stack, display, arm, pose, buffers, light);
        }
    }
    @Inject(method="renderArmWithItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at=@At(value="INVOKE", target="Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", shift=At.Shift.AFTER), require=0)
    private void betterWhips$captureDarkHarvestHand(LivingEntity holder, ItemStack item, ItemDisplayContext context,
            HumanoidArm arm, PoseStack stack, MultiBufferSource source, int packedLight, CallbackInfo ci) {
        TerrariaWhipClient.captureArmEnd(holder, arm, stack);
    }
}
