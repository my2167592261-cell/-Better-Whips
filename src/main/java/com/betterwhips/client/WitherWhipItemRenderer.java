package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.Minecraft;
import com.betterwhips.item.WitherWhipItem;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class WitherWhipItemRenderer extends BlockEntityWithoutLevelRenderer {

    public WitherWhipItemRenderer(BlockEntityRenderDispatcher blockEntityRenderDispatcher,
                                      EntityModelSet entityModelSet) {
        super(blockEntityRenderDispatcher, entityModelSet);
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack poseStack,
                             MultiBufferSource bufferSource, int packedLight, int packedOverlay) {
        boolean held = context.firstPerson()
                || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        poseStack.pushPose();

        poseStack.translate(0.5F, 0.5F, 0.5F);
        applyDisplayTransform(context, poseStack);

        WitherWhipPhysics.RenderContext renderContext =
                WitherWhipPhysics.currentRenderContext();
        if (held && renderContext != null) {

            WitherWhipPhysics.captureRenderedSocket(poseStack, renderContext);
        }

        net.minecraft.world.entity.LivingEntity holder = held && renderContext != null ? renderContext.holder
                : (context.firstPerson() ? Minecraft.getInstance().player : null);
        if (held && renderContext != null && WhipShadowPass.active(context,renderContext.holder)) {
            try { WitherWhipPhysics.renderShadow(poseStack,renderContext,bufferSource); }
            finally { poseStack.popPose(); }
            return;
        }

        VertexConsumer consumer = ItemRenderer.getFoilBufferDirect(bufferSource,
                WitherWhipPhysics.modelRenderType(held && renderContext != null ? renderContext.holder
                        : (context.firstPerson() ? Minecraft.getInstance().player : null)), true, stack.hasFoil());
        WitherWhipGeometry.renderModel(holder).renderHandle(
                poseStack, consumer, LightTexture.FULL_BRIGHT, packedOverlay);
        WitherFormPulse.Frame frame=WitherFormPulse.sample(holder);
        if (context.firstPerson() && renderContext != null) {
            WitherWhipPhysics.renderBodyPasses(holder,frame,bufferSource,stack.hasFoil(),
                    body -> WitherWhipPhysics.renderFirstPersonHandLash(poseStack,renderContext,body,packedOverlay));
        }
        if (held && WitherWhipPhysics.armorActive(holder)) {
            VertexConsumer armor = bufferSource.getBuffer(WitherWhipPhysics.armorRenderType(holder,
                    Minecraft.getInstance().getFrameTime()));
            WitherWhipGeometry.renderArmor(() -> {
                WitherWhipGeometry.renderModel(holder).renderHandle(poseStack, armor, LightTexture.FULL_BRIGHT, packedOverlay);
                if (context.firstPerson() && renderContext != null) {
                    WitherFormPulse.render(frame,false,()->WitherWhipPhysics.renderFirstPersonHandLash(poseStack,renderContext,armor,packedOverlay));
                    WitherFormPulse.render(frame,true,()->WitherWhipPhysics.renderFirstPersonHandLash(poseStack,renderContext,armor,packedOverlay));
                }
            });
        }
        if (!held) {

            WitherWhipGeometry.renderModel(holder).renderStoredCoil(
                    poseStack, consumer, LightTexture.FULL_BRIGHT, packedOverlay,
                    Minecraft.getInstance().level == null || WitherWhipItem.hasHead(stack,
                            Minecraft.getInstance().level.getGameTime()));
        }
        poseStack.popPose();
    }

    private static void applyDisplayTransform(ItemDisplayContext context, PoseStack stack) {
        if (context.firstPerson()) {
            stack.translate(0.0F, -0.18F, 0.0F);
            stack.scale(1.0F, 1.0F, 1.0F);
            return;
        }
        if (context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) {
            stack.translate(0.0F, -0.17F, 0.0F);
            stack.scale(1.0F, 1.0F, 1.0F);
            return;
        }
        if (context == ItemDisplayContext.GUI) {

            stack.translate(-0.375F, -0.30F, 0.0F);
            stack.mulPose(Axis.YP.rotationDegrees(24.0F));
            stack.mulPose(Axis.ZP.rotationDegrees(-34.0F));
            stack.scale(0.10F, 0.10F, 0.10F);
            return;
        }
        if (context == ItemDisplayContext.GROUND) {

            stack.translate(0.0F, -0.24F, 0.0F);
            stack.mulPose(Axis.YP.rotationDegrees(24.0F));
            stack.mulPose(Axis.ZP.rotationDegrees(-34.0F));
            stack.scale(0.10F, 0.10F, 0.10F);
            return;
        }
        if (context == ItemDisplayContext.FIXED) {
            stack.translate(0.0F, -0.34F, 0.0F);
            stack.mulPose(Axis.YP.rotationDegrees(18.0F));
            stack.mulPose(Axis.ZP.rotationDegrees(-28.0F));
            stack.scale(0.18F, 0.18F, 0.18F);
            return;
        }
        if (context == ItemDisplayContext.HEAD) {
            stack.translate(0.0F, -0.30F, 0.0F);
            stack.scale(0.18F, 0.18F, 0.18F);
            return;
        }
        stack.translate(0.0F, -0.32F, 0.0F);
        stack.mulPose(Axis.ZP.rotationDegrees(-30.0F));
        stack.scale(0.18F, 0.18F, 0.18F);
    }
}
