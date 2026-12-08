package com.betterwhips.client;

import com.betterwhips.sculk.SculkWhipSolver;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class SculkWhipItemRenderer extends BlockEntityWithoutLevelRenderer {
    public SculkWhipItemRenderer(BlockEntityRenderDispatcher dispatcher, EntityModelSet models){super(dispatcher,models);}
    @Override public void renderByItem(ItemStack stack,ItemDisplayContext context,PoseStack pose,MultiBufferSource buffers,int light,int overlay){
        var mc=Minecraft.getInstance();boolean held=context.firstPerson()||context==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||context==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var ctx=SculkWhipClient.context();Player holder=held&&ctx!=null&&ctx.holder() instanceof Player p?p:null;
        boolean shadow=holder!=null&&WhipShadowPass.active(context,holder);
        float partial=shadow?WhipShadowPass.partial():mc.getFrameTime();
        var visual=holder==null?null:shadow?SculkWhipClient.shadowVisual(holder,ctx.arm(),partial):SculkWhipClient.visual(holder,ctx.arm(),partial);
        double time=mc.level==null?System.nanoTime()/50_000_000.0:mc.level.getGameTime()+partial;
        double open=0,pulseAge=1e6,length=0;Vec3[] world=null;
        if(visual!=null){time=visual.time();pulseAge=visual.pulseAge();length=visual.length();open=visual.open();if(length>1e-6)world=visual.points();}
        pose.pushPose();pose.translate(.5,.5,.5);
        if(held)pose.translate(0,-.18,0);else{pose.translate(0,-.25,0);pose.mulPose(Axis.YP.rotationDegrees(25));pose.mulPose(Axis.ZP.rotationDegrees(-35));pose.scale(.60f,.60f,.60f);}
        if(shadow){
            try{
                SculkWhipGeometry.handle(pose,buffers,light,overlay,false,time,pulseAge>=0&&pulseAge<40,open);
                if(world!=null&&length>1e-6){
                    int first=Math.max(0,44-(int)Math.ceil(length/.25-1e-7));
                    Vec3[] path=WhipShadowPass.attach(world,WhipShadowPass.world(pose,new Vec3(0,SculkWhipGeometry.SOCKET,0)),first);
                    if(path!=null){
                        Vec3 origin=WhipShadowPass.origin();for(int i=0;i<path.length;i++)path[i]=path[i].subtract(origin);
                        final double t=time,pa=pulseAge,len=length;
                        WhipShadowPass.worldPose(pose,()->SculkWhipGeometry.rope(pose,buffers,light,overlay,false,t,pa,len,path));
                    }
                }
            }finally{pose.popPose();}return;
        }
        SculkWhipGeometry.handle(pose,buffers,light,overlay,stack.hasFoil(),time,pulseAge>=0&&pulseAge<40,open);
        if(holder!=null&&!ShaderCompat.isIrisShadowPass()){
            var capture=WhipWorldRenderSpace.capture(holder,mc.gameRenderer.getMainCamera(),ctx.firstPerson());
            Matrix4f hand=new Matrix4f(pose.last().pose());float determinant=hand.determinant();
            if(capture!=null&&Float.isFinite(determinant)&&Math.abs(determinant)>1e-8){
                Vector3f v=hand.transformPosition(new Vector3f(0,(float)SculkWhipGeometry.SOCKET,0));
                Vec3 socket=capture.toWorld(new Vec3(v.x,v.y,v.z));
                Vector3f tipAxis=hand.transformPosition(new Vector3f(0,(float)SculkWhipGeometry.SOCKET+1,0));
                Vec3 axis=capture.toWorld(new Vec3(tipAxis.x,tipAxis.y,tipAxis.z)).subtract(socket).normalize();
                SculkWhipClient.captureSocket(holder,ctx.arm(),socket,axis);
                if(world!=null){
                    Matrix4f inverse=hand.invert();
                    int first=Math.max(0,44-(int)Math.ceil(length/.25-1e-7));
                    Vec3[] local=new Vec3[world.length];
                    // Like the mature renderers, translate the sampled curve to the exact socket.
                    // No first-link rotation, neck re-solving, or distal re-parenting in render.
                    Vec3 offset=socket.subtract(world[first]);
                    for(int i=0;i<world.length;i++){
                        if(i<=first){local[i]=new Vec3(0,SculkWhipGeometry.SOCKET,0);continue;}
                        Vector3f q=inverse.transformPosition(capture.toVertex(world[i].add(offset)).toVector3f());local[i]=new Vec3(q.x,q.y,q.z);
                    }
                    SculkWhipGeometry.rope(pose,buffers,light,overlay,stack.hasFoil(),time,pulseAge,length,local);
                }
            }
        }
        pose.popPose();
    }
}
