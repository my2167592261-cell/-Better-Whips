package com.betterwhips.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryStack;

public final class PossessionLatePass {
    private record Frame(ClientLevel level, long tick, PoseStack pose, Matrix4f projection,
                         Matrix4f modelView, VertexSorting sorting, Camera camera, float partial, RenderLevelStageEvent relay, boolean possession) { }
    private static Frame pending;

    private PossessionLatePass() { }

    public static void capture(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ShaderCompat.isIrisShadowPass()) return;
        pending = null;
        Minecraft mc = Minecraft.getInstance();
        if (!ShaderCompat.isShaderPackInUse() || mc.level == null) return;
        boolean possession=PossessionWhipHitEffects.hasActiveEffects()||PossessionOmenVisuals.hasActiveEffects();
        boolean relay=RelayVisuals.pendingEffects(event.getPartialTick());
        if(!possession&&!relay)return;
        PoseStack copy = new PoseStack();
        PoseStack.Pose source = WhipWorldRenderSpace.pose(event).last();
        copy.last().pose().set(source.pose()); copy.last().normal().set(source.normal());

        RenderLevelStageEvent snapshot=relay?new RenderLevelStageEvent(event.getStage(),
                event.getLevelRenderer(),copy,new Matrix4f(event.getProjectionMatrix()),event.getRenderTick(),
                event.getPartialTick(),event.getCamera(),event.getFrustum()):null;
        pending = new Frame(mc.level, mc.level.getGameTime(), copy, new Matrix4f(event.getProjectionMatrix()),
                new Matrix4f(RenderSystem.getModelViewMatrix()), RenderSystem.getVertexSorting(),
                event.getCamera(), event.getPartialTick(),snapshot,possession);
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) { pending = null; }

    public static void renderAfterWorld() {
        RelayHands.finishWorld();
        Frame frame = pending;
        pending = null;
        if (frame == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (!ShaderCompat.isShaderPackInUse() || ShaderCompat.isIrisShadowPass()
                || mc.level != frame.level || mc.level.getGameTime() != frame.tick) return;
        try (RenderState state = new RenderState()) {
            mc.getMainRenderTarget().bindWrite(false);
            RenderSystem.viewport(0, 0, mc.getMainRenderTarget().viewWidth, mc.getMainRenderTarget().viewHeight);
            RenderSystem.setProjectionMatrix(frame.projection, frame.sorting);
            RenderSystem.getModelViewStack().pushPose(); state.pushed = true;
            RenderSystem.getModelViewStack().last().pose().set(frame.modelView);
            RenderSystem.applyModelViewMatrix(); RenderSystem.setShaderColor(1, 1, 1, 1);
            if(frame.relay!=null){
                RenderSystem.colorMask(true,true,true,true);
                RelayRedLight.drawLight(frame.relay);
                RelayVisuals.drawEffects(frame.relay);
            }
            if(frame.possession){
                PossessionWhipHitEffects.render(frame.pose, frame.camera, frame.partial);
                PossessionOmenVisuals.render(frame.pose, frame.camera, frame.partial);
            }
        }
    }

    private static final class RenderState implements AutoCloseable {
        final Matrix4f projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        final VertexSorting sorting = RenderSystem.getVertexSorting();
        final ShaderInstance shader = RenderSystem.getShader();
        final float[] tint = RenderSystem.getShaderColor().clone();
        final int texture = RenderSystem.getShaderTexture(0);
        final int program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        final int vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        final int arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        final int drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        final int readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        final int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        final boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        final int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        final int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        final int eqRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), eqAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        final int[] viewport = new int[4];
        final boolean[] color = new boolean[4];
        final int boundTexture;
        boolean pushed;

        RenderState() {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                var view = stack.mallocInt(4); GL11.glGetIntegerv(GL11.GL_VIEWPORT, view);
                var mask = stack.malloc(4); GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
                for (int i = 0; i < 4; i++) { viewport[i] = view.get(i); color[i] = mask.get(i) != 0; }
            }
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            boundTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            RenderSystem.activeTexture(activeTexture);
        }

        @Override public void close() {
            if (pushed) { RenderSystem.getModelViewStack().popPose(); RenderSystem.applyModelViewMatrix(); }
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShaderColor(tint[0], tint[1], tint[2], tint[3]);
            RenderSystem.setShader(() -> shader); RenderSystem.setShaderTexture(0, texture);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0); GlStateManager._bindTexture(boundTexture);
            RenderSystem.activeTexture(activeTexture);
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            RenderSystem.depthFunc(depthFunc); RenderSystem.depthMask(depthMask);
            if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            GL20.glBlendEquationSeparate(eqRgb, eqAlpha);
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            RenderSystem.colorMask(color[0], color[1], color[2], color[3]);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            BufferUploader.invalidate();
            GlStateManager._glBindVertexArray(vao); GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, arrayBuffer);
            GlStateManager._glUseProgram(program);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
        }
    }
}
