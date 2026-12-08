package com.betterwhips.client;

import com.betterwhips.terraria.TerrariaWhipMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

public final class TerrariaWhipIconRenderer {
    private static final RenderType DARK=RenderType.entityCutoutNoCull(
            new ResourceLocation("better_whips","textures/item/dark_harvest_icon.png"));
    private static final RenderType POSSESSION=RenderType.entityCutoutNoCull(
            new ResourceLocation("better_whips","textures/item/possession_icon.png"));
    private TerrariaWhipIconRenderer(){}

    public static void render(TerrariaWhipMotion.Kind kind,ItemDisplayContext context,
                              PoseStack stack,MultiBufferSource source,int overlay){
        stack.pushPose();
        try {
            stack.translate(.5,.5,.5);
            if(context==ItemDisplayContext.GROUND){
                stack.mulPose(Axis.XP.rotationDegrees(75));
                stack.scale(.65f,.65f,.65f);
            }else if(context==ItemDisplayContext.FIXED){
                stack.scale(.95f,.95f,.95f);
            }else if(context==ItemDisplayContext.HEAD){
                stack.scale(.7f,.7f,.7f);
            }
            float aspect=kind==TerrariaWhipMotion.Kind.DARK_HARVEST?32f/40f:34f/40f;
            float w=.84f,h=.84f*aspect;
            float left=-w*.5f,right=w*.5f,bottom=-h*.5f,top=h*.5f;
            VertexConsumer out=source.getBuffer(kind==TerrariaWhipMotion.Kind.DARK_HARVEST?DARK:POSSESSION);
            Matrix4f m=stack.last().pose();Matrix3f n=stack.last().normal();
            quad(out,m,n,left,bottom,right,top,overlay);
        } finally {stack.popPose();}
    }
    private static void quad(VertexConsumer out,Matrix4f m,Matrix3f n,float left,float bottom,
                             float right,float top,int overlay){
        vertex(out,m,n,left,bottom,0,.0f,1f,overlay);
        vertex(out,m,n,right,bottom,0,1f,1f,overlay);
        vertex(out,m,n,right,top,0,1f,0f,overlay);
        vertex(out,m,n,left,top,0,0f,0f,overlay);
    }
    private static void vertex(VertexConsumer out,Matrix4f mat,Matrix3f normal,float x,float y,
                               float z,float u,float v,int overlay){
        out.vertex(mat,x,y,z).color(255,255,255,255).uv(u,v)
                .overlayCoords(overlay).uv2(LightTexture.FULL_BRIGHT)
                .normal(normal,0,0,1).endVertex();
    }
}
