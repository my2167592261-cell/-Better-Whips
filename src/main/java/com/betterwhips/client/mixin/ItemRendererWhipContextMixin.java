package com.betterwhips.client.mixin;

import com.betterwhips.client.WhipRenderContext;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ItemRenderer.class)
public abstract class ItemRendererWhipContextMixin {
    @WrapMethod(method="renderStatic(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/level/Level;III)V")
    private void betterWhips$itemOwner(LivingEntity entity, ItemStack stack, ItemDisplayContext display,
                                      boolean leftHand, PoseStack pose, MultiBufferSource buffers, Level level,
                                      int light, int overlay, int seed, Operation<Void> original) {
        try (var scope = WhipRenderContext.itemCall(entity, stack, display)) {
            original.call(entity, stack, display, leftHand, pose, buffers, level, light, overlay, seed);
        }
    }

    @WrapMethod(method="render(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/client/resources/model/BakedModel;)V")
    private void betterWhips$heldModel(ItemStack stack, ItemDisplayContext display, boolean left,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay,
            net.minecraft.client.resources.model.BakedModel model, Operation<Void> original) {
        if (stack.getItem() instanceof com.betterwhips.relay.RelayItem
                && com.betterwhips.client.RelayHands.customItem(stack,display,pose,buffers)) return;
        original.call(stack,display,left,pose,buffers,light,overlay,model);
    }
}
