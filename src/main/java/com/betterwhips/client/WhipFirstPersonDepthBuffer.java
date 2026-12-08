package com.betterwhips.client;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/** Keeps world occlusion when Veil binds a separate first-person depth buffer. */
public final class WhipFirstPersonDepthBuffer {
    private static int worldFramebuffer = -1;
    private static int width, height;

    private WhipFirstPersonDepthBuffer() {}

    public static int prepareClearMask(int mask) {
        worldFramebuffer = -1;
        if ((mask & GL11.GL_DEPTH_BUFFER_BIT) == 0 || !WhipFirstPersonDepth.shouldPreserveWorldDepth()) return mask;
        if (!VeilPresence.PRESENT) return mask & ~GL11.GL_DEPTH_BUFFER_BIT;

        // Veil must clear its OWN depth attachment each frame. Retaining that
        // attachment would keep stale hand depth, rather than world depth.
        var target = Minecraft.getInstance().getMainRenderTarget();
        capture(GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING), target.width, target.height);
        return mask;
    }

    private static void capture(int framebuffer, int targetWidth, int targetHeight) {
        worldFramebuffer = framebuffer;
        width = targetWidth;
        height = targetHeight;
    }

    public static void beforeRenderHand() {
        int source = worldFramebuffer;
        worldFramebuffer = -1; // Consume once, including skipped/incompatible targets.
        if (source <= 0 || width <= 0 || height <= 0) return;
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (source == draw || draw == 0) return;
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        try {
            int targetSamples = GL11.glGetInteger(GL13.GL_SAMPLES);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, source);
            int sourceSamples = GL11.glGetInteger(GL13.GL_SAMPLES);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            if (sourceSamples != targetSamples) return;
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, source);
            // Blitting depth requires matching attachment formats. Leave Veil's
            // clean buffer alone for an unusual framebuffer supplied by a mod.
            if (!sameDepthFormat()) return;
            if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, width, height,
                    GL11.GL_DEPTH_BUFFER_BIT, GL11.GL_NEAREST);
        } finally {
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
        }
    }

    private static boolean sameDepthFormat() {
        int sourceType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_READ_FRAMEBUFFER,
                GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        int targetType = GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER,
                GL30.GL_DEPTH_ATTACHMENT, GL30.GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE);
        if (sourceType == GL11.GL_NONE || targetType == GL11.GL_NONE) return false;
        for (int property : new int[] {GL30.GL_FRAMEBUFFER_ATTACHMENT_DEPTH_SIZE,
                GL30.GL_FRAMEBUFFER_ATTACHMENT_STENCIL_SIZE, GL30.GL_FRAMEBUFFER_ATTACHMENT_COMPONENT_TYPE}) {
            if (GL30.glGetFramebufferAttachmentParameteri(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, property)
                    != GL30.glGetFramebufferAttachmentParameteri(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, property)) return false;
        }
        return true;
    }

    private static final class VeilPresence {
        static final boolean PRESENT = ModList.get() != null && ModList.get().isLoaded("veil");
    }
}
