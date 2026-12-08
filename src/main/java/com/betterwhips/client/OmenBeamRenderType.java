package com.betterwhips.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;

import java.io.IOException;

/** Continuous emissive ribbon sampled from one original projectile pixel row.
 * Geometry supplies the curve; GLSL preserves that row's RGB and alpha across
 * the width. There are no repeated sprites or synthetic light-core colors.
 */
public final class OmenBeamRenderType extends RenderType {
    private static volatile ShaderInstance shader;
    private static final RenderType BEAM=create("better_whips_omen_shader_beam",
            DefaultVertexFormat.POSITION_TEX_COLOR,VertexFormat.Mode.QUADS,16384,false,false,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(()->shader))
                    .setTextureState(new TextureStateShard(new ResourceLocation(
                            "better_whips","textures/effect/possession_omen_bolt.png"),false,false))
                    .setTransparencyState(ADDITIVE_TRANSPARENCY)
                    .setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE)
                    .setOutputState(MAIN_TARGET)
                    .createCompositeState(false));
    private OmenBeamRenderType(String name, VertexFormat format, VertexFormat.Mode mode,
                                int bufferSize,boolean affectsCrumbling,boolean sortOnUpload,
                                Runnable setupState,Runnable clearState) {
        super(name,format,mode,bufferSize,affectsCrumbling,sortOnUpload,setupState,clearState);
    }
    public static boolean ready(){return shader!=null;}
    public static RenderType renderType(){
        return BEAM;
    }
    public static void registerShaders(RegisterShadersEvent event){
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("better_whips","omen_homing_beam"),
                    DefaultVertexFormat.POSITION_TEX_COLOR),instance->shader=instance);
        }catch(IOException exception){
            throw new IllegalStateException("Could not load omen homing beam shader",exception);
        }
    }
}
