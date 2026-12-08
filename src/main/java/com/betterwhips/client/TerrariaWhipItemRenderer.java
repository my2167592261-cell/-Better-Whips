package com.betterwhips.client;

import com.betterwhips.terraria.TerrariaWhipMotion;
import com.betterwhips.terraria.TerrariaWhipItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class TerrariaWhipItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final TerrariaWhipMotion.Kind kind;

    public TerrariaWhipItemRenderer(BlockEntityRenderDispatcher dispatcher,EntityModelSet models,
                                    TerrariaWhipMotion.Kind kind){
        super(dispatcher,models);
        this.kind=kind;
    }

    @Override
    public void renderByItem(ItemStack item,ItemDisplayContext context,PoseStack stack,
                             MultiBufferSource buffer,int light,int overlay){
        TerrariaWhipMotion.Kind actual=item.getItem() instanceof TerrariaWhipItem whipItem
                ?whipItem.kind():kind;
        boolean held=context.firstPerson()||context==ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                ||context==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        if (!held) {
            TerrariaWhipIconRenderer.render(actual, context, stack, buffer, overlay);
            return;
        }
        if(TerrariaWhipClient.renderShadowHeld(actual,context,stack,buffer,light,overlay))return;
        boolean attacking = TerrariaWhipClient.isHeldWhipAttacking(actual);
        TerrariaWhipGeometry geometry = TerrariaWhipGeometry.renderModel(actual);
        if (geometry != TerrariaWhipGeometry.INSTANCE) {
            if (!attacking || actual == TerrariaWhipMotion.Kind.POSSESSION) {
                geometry.renderBlockHand(actual, stack, buffer, light, overlay, !attacking);
            }
        } else if (!attacking) {
            TerrariaWhipIconRenderer.render(actual, context, stack, buffer, overlay);
        }
    }
}
