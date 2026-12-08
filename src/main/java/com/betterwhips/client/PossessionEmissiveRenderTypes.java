package com.betterwhips.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** Unlit, nearest-sampled sphere frames plus a separate additive soft halo.
 * Every writer uses POSITION_TEX_COLOR. No entity light/overlay attributes
 * and no depth writes, including while a phantom fades.
 */
final class PossessionEmissiveRenderTypes extends RenderType {
    static final RenderType HALO=create("better_whips_possession_omen_radial_glow",
            DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,4096,false,true,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new TextureStateShard(new ResourceLocation(
                            "better_whips","textures/effect/phantasmal_halo.png"),false,false))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setLightmapState(NO_LIGHTMAP)
                    .setOverlayState(NO_OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    static final RenderType FRAME_0=sprite("phantasmal_sphere_0.png");
    static final RenderType FRAME_1=sprite("phantasmal_sphere_1.png");
    // One additive, full-bright texture pass for both projectile and ghosts.
    // No coplanar entity/emissive pair and no depth writes.
    static final RenderType BOLT=create("better_whips_possession_omen_bolt",
            DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,16384,false,false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                    .setTextureState(new TextureStateShard(new ResourceLocation(
                            "better_whips","textures/effect/possession_omen_bolt.png"),false,false))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setLightmapState(NO_LIGHTMAP)
                    .setOverlayState(NO_OVERLAY)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));

    private static RenderType sprite(String texture){
        return create("better_whips_possession_omen_sprite_"+texture,
                DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,4096,false,true,
                CompositeState.builder()
                        .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new TextureStateShard(new ResourceLocation(
                                "better_whips","textures/effect/"+texture),false,false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setLightmapState(NO_LIGHTMAP)
                        .setOverlayState(NO_OVERLAY)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(MAIN_TARGET)
                        .createCompositeState(false));
    }

    private PossessionEmissiveRenderTypes(String name,VertexFormat format,VertexFormat.Mode mode,
            int bufferSize,boolean affectsCrumbling,boolean sortOnUpload,Runnable setup,Runnable clear){
        super(name,format,mode,bufferSize,affectsCrumbling,sortOnUpload,setup,clear);
    }
}
