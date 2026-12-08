package com.betterwhips.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.RegisterShadersEvent;
import java.io.IOException;

/** Local surface coverage sampling at full scene depth; no offscreen framebuffer. */
final class CastlevaniaFlameShader extends RenderType {
    private static volatile ShaderInstance shader;
    static final RenderType PIXEL=create("better_whips_castlevania_flame_spatial",
            DefaultVertexFormat.NEW_ENTITY,VertexFormat.Mode.QUADS,16384,false,true,
            CompositeState.builder()
                    .setShaderState(new ShaderStateShard(()->shader))
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                    .setCullState(NO_CULL).setDepthTestState(LEQUAL_DEPTH_TEST)
                    .setWriteMaskState(COLOR_WRITE).setOutputState(MAIN_TARGET)
                    .createCompositeState(false));
    private CastlevaniaFlameShader(String name,VertexFormat format,VertexFormat.Mode mode,
            int size,boolean crumbling,boolean sort,Runnable setup,Runnable clear){
        super(name,format,mode,size,crumbling,sort,setup,clear);
    }
    static boolean available(){return shader!=null&&!ShaderCompat.isShaderPackInUse();}
    static void registerShaders(RegisterShadersEvent event){
        shader=null;
        try{
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    new ResourceLocation("better_whips","castlevania_flame_spatial"),
                    DefaultVertexFormat.NEW_ENTITY),loaded->shader=loaded);
        }catch(IOException|RuntimeException exception){
            LogUtils.getLogger().warn("Could not load Castlevania pixel flame shader; using original continuous flame",exception);
        }
    }
}
