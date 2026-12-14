package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public abstract class WhipItemRendererBase extends BlockEntityWithoutLevelRenderer {
    protected WhipItemRendererBase(BlockEntityRenderDispatcher dispatcher, EntityModelSet models) {
        super(dispatcher, models);
    }
    @Override public final void renderByItem(ItemStack stack, ItemDisplayContext display, PoseStack pose,
                                              MultiBufferSource buffers, int light, int overlay) {
        ItemDisplayContext effective = WhipRenderContext.effectiveDisplay(stack, display);
        long started=WhipRenderDiagnostics.start();
        var kind=started==0?null:ShaderCompat.isIrisShadowPass()?WhipRenderDiagnostics.Kind.ITEM_SHADOW:
                effective.firstPerson()?WhipRenderDiagnostics.Kind.ITEM_HAND:WhipRenderDiagnostics.Kind.ITEM_OTHER;
        try (var scope = WhipRenderContext.forItem(stack, display, effective);
             var view=WhipWorldRenderSpace.itemView(WhipRenderContext.currentPlayer(),effective.firstPerson())) {
            renderWhip(stack, effective, pose, buffers, light, overlay);
        } finally {if(kind!=null)WhipRenderDiagnostics.end(kind,started);}
    }
    protected abstract void renderWhip(ItemStack stack, ItemDisplayContext display, PoseStack pose,
                                       MultiBufferSource buffers, int light, int overlay);
}
