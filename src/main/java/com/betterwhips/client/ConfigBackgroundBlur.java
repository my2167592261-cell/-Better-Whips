package com.betterwhips.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Screen-local blur; never changes GameRenderer's active world post-effect. */
final class ConfigBackgroundBlur implements AutoCloseable {
    private PostChain chain;
    private RenderTarget target;
    private int width, height;
    private boolean failed;

    void render(Minecraft minecraft, GuiGraphics graphics, float partialTick) {
        if (failed) return;
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        graphics.flush();
        // PostPass installs its own pixel-space orthographic projection.
        RenderSystem.backupProjectionMatrix();
        try {
            if (chain == null || target != main) {
                close();
                chain = new PostChain(minecraft.getTextureManager(), minecraft.getResourceManager(), main,
                        new ResourceLocation("better_whips", "shaders/post/config_background_blur.json"));
                target = main;
            }
            if (width != main.width || height != main.height) {
                chain.resize(main.width, main.height);
                width = main.width;
                height = main.height;
            }
            chain.process(partialTick);
        } catch (Exception e) {
            failed = true;
            close();
            LogUtils.getLogger().warn("Better Whips configuration blur unavailable; using dimmed background", e);
        } finally {
            main.bindWrite(true);
            RenderSystem.restoreProjectionMatrix();
            RenderSystem.disableScissor();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(true);
            // The world/post-pass depth must not occlude the GUI drawn next.
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(1, 1, 1, 1);
        }
    }

    @Override
    public void close() {
        if (chain != null) chain.close();
        chain = null;
        target = null;
        width = height = 0;
    }
}
