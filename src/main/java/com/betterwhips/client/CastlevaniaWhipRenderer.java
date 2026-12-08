package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipItem;
import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import java.util.function.Consumer;

public final class CastlevaniaWhipRenderer extends BlockEntityWithoutLevelRenderer {
    private CastlevaniaWhipRenderer(Minecraft mc){super(mc.getBlockEntityRenderDispatcher(),mc.getEntityModels());}

    public static void initialize(Consumer<IClientItemExtensions> consumer){
        consumer.accept(new IClientItemExtensions(){
            private CastlevaniaWhipRenderer renderer;
            @Override public BlockEntityWithoutLevelRenderer getCustomRenderer(){if(renderer==null)renderer=new CastlevaniaWhipRenderer(Minecraft.getInstance());return renderer;}
            @Override public boolean applyForgeHandTransform(PoseStack stack,LocalPlayer player,HumanoidArm arm,ItemStack item,float partial,float equip,float swing){
                CastlevaniaWhipClient.applyFirstPersonItemTransform(stack,player,arm,partial,equip);return true;
            }
        });
    }

    @Override public void renderByItem(ItemStack item,ItemDisplayContext context,PoseStack stack,MultiBufferSource buffer,int light,int overlay){
        if(!(item.getItem() instanceof CastlevaniaWhipItem whip))return;
        boolean held=context.firstPerson()||context==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||context==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var geometry=CastlevaniaWhipGeometry.get(whip.kind());
        stack.pushPose();stack.translate(.5,.5,.5);
        if(held){
            stack.translate(0,context.firstPerson()?-.18:-.17,0);
            CastlevaniaWhipClient.orientHeld(whip.kind(),stack);
            if(CastlevaniaWhipClient.shadowActive(context)){
                try{CastlevaniaWhipClient.renderShadow(whip.kind(),stack,buffer,light,overlay);}finally{stack.popPose();}return;
            }
            var out=buffer.getBuffer(geometry.type);
            geometry.renderHandle(stack,out,light,overlay);
            CastlevaniaWhipClient.renderHeldLash(whip.kind(),stack,out,buffer,light,overlay);
        }else{
            double scale=.78/(whip.kind().length+.65);
            stack.mulPose(Axis.ZP.rotationDegrees(-35));
            stack.scale((float)scale,(float)scale,(float)scale);
            stack.translate(0,-whip.kind().length*.43,0);
            int packed=context==ItemDisplayContext.GUI?LightTexture.FULL_BRIGHT:light;
            var out=buffer.getBuffer(geometry.type);geometry.renderHandle(stack,out,packed,overlay);
            Vec3[] points={new Vec3(0,4.5/16.0,0),new Vec3(0,4.5/16.0+whip.kind().length,0)};
            geometry.renderLash(points,new Vec3(1,0,0),stack,out,Vec3.ZERO,packed,overlay);
        }
        stack.popPose();
    }
}
