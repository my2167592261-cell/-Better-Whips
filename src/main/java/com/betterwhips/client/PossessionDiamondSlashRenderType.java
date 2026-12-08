package com.betterwhips.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;

import java.io.IOException;

/** Texture-free blade glint. Only adds light; never writes depth or dark edges. */
public final class PossessionDiamondSlashRenderType extends RenderType {
    private static volatile ShaderInstance shader;

    private static final RenderType PROCEDURAL = create(
            "better_whips_possession_diamond_slash",
            DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 2048,
            false, false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(() -> shader))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private PossessionDiamondSlashRenderType(String name, VertexFormat format,
                                             VertexFormat.Mode mode, int bufferSize,
                                             boolean affectsCrumbling, boolean sortOnUpload,
                                             Runnable setupState, Runnable clearState) {
        super(name, format, mode, bufferSize, affectsCrumbling, sortOnUpload, setupState, clearState);
    }

    public static boolean ready() { return shader != null; }

    public static RenderType renderType() {
        return PROCEDURAL;
    }

    public static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("better_whips", "possession_diamond_slash"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), instance -> shader = instance);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot load Possession blade glint shader", exception);
        }
    }
}
