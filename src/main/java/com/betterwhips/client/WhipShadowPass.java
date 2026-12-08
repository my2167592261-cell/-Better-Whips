package com.betterwhips.client;

import com.betterwhips.config.WhipShadowConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.ArrayDeque;

/** Shadow-only view of the dispatcher. Never calls a solver, captures a gameplay socket,
 * uses camera FOV, performs view occlusion, or flushes a caller-owned buffer. */
public final class WhipShadowPass {
    private static final ThreadLocal<ArrayDeque<Frame>> FRAMES = new ThreadLocal<>();
    private record Frame(Player player, float partial, Vec3 origin, Matrix4f pose, Matrix3f normal, Matrix4f inverse) {}
    private WhipShadowPass() {}
    public static void begin(Entity entity,double x,double y,double z,float partial,PoseStack stack) {
        if (!(entity instanceof Player player) || !ShaderCompat.isIrisShadowPass() || !WhipShadowConfig.enabled()) return;
        Matrix4f pose=new Matrix4f(stack.last().pose());
        float det=pose.determinant();
        if (!Float.isFinite(det) || Math.abs(det)<1e-8F) return;
        // Dispatcher coordinates are already camera-relative, including during a light-view pass.
        Vec3 origin=new Vec3(Mth.lerp(partial,entity.xOld,entity.getX())-x,
                Mth.lerp(partial,entity.yOld,entity.getY())-y,Mth.lerp(partial,entity.zOld,entity.getZ())-z);
        ArrayDeque<Frame> q=FRAMES.get();if(q==null){q=new ArrayDeque<>();FRAMES.set(q);}
        q.push(new Frame(player,partial,origin,pose,new Matrix3f(stack.last().normal()),new Matrix4f(pose).invert()));
    }
    public static void end(Entity entity) {
        var q=FRAMES.get();if(q!=null&&!q.isEmpty()&&q.peek().player==entity){q.pop();if(q.isEmpty())FRAMES.remove();}
    }
    private static Frame frame(){var q=FRAMES.get();return q==null?null:q.peek();}
    static boolean active(ItemDisplayContext context,LivingEntity holder){
        var f=frame();return f!=null&&f.player==holder&&ShaderCompat.isIrisShadowPass()&&WhipShadowConfig.enabled()&&!holder.isInvisible()&&holder.isAlive()&&
            (context==ItemDisplayContext.THIRD_PERSON_LEFT_HAND||context==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }
    static float partial(){return frame().partial;}
    static Vec3 origin(){return frame().origin;}
    static Player player(){return frame().player;}
    static Vec3 world(PoseStack local,Vec3 p){
        Frame f=frame();Vector3f v=local.last().pose().transformPosition(p.toVector3f());
        f.inverse.transformPosition(v);return f.origin.add(v.x,v.y,v.z);
    }
    static void worldPose(PoseStack stack,Runnable render){
        Frame f=frame();stack.pushPose();
        try{stack.last().pose().set(f.pose);stack.last().normal().set(f.normal);render.run();}
        finally{stack.popPose();}
    }
    static VertexConsumer cutout(MultiBufferSource buffers,ResourceLocation texture){return buffers.getBuffer(RenderType.entityCutoutNoCull(texture));}
    static Vec3[] sample(Vec3[] from,Vec3[] to,float partial){
        if(from==null||to==null||from.length!=to.length||from.length<2)return null;
        Vec3[] p=new Vec3[to.length];
        for(int i=0;i<p.length;i++){if(from[i]==null||to[i]==null)return null;p[i]=from[i].lerp(to[i],partial);if(!finite(p[i]))return null;}
        return p;
    }
    static boolean finite(Vec3 p){return p!=null&&Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    static Vec3[] attach(Vec3[] points,Vec3 socket,int first){
        if(points==null||first<0||first>=points.length-1||!finite(socket)||!finite(points[first]))return null;
        Vec3 delta=socket.subtract(points[first]);if(delta.lengthSqr()>16)return null;
        Vec3[] p=points.clone();for(int i=0;i<p.length;i++){if(!finite(p[i]))return null;p[i]=i<=first?socket:p[i].add(delta.scale(1-(i-first)/(double)(p.length-1-first)));}return p;
    }
    @FunctionalInterface interface Segment {void draw(int index,PoseStack pose,VertexConsumer out);}
    static void segments(PoseStack stack,VertexConsumer out,Vec3[] path,float[] rest,float tipScale,Segment segment){
        if(path==null||rest==null)return;
        Vec3 camera=origin();worldPose(stack,()->{
            int n=Math.min(path.length-1,rest.length);
            for(int i=0;i<n;i++){
                Vec3 start=path[i],end=path[i+1];if(!finite(start)||!finite(end))continue;
                Vec3 d=end.subtract(start);double len=d.length();if(len<1e-6||rest[i]<1e-6)continue;
                Vec3 v=d.scale(1/len);stack.pushPose();
                try{stack.translate(start.x-camera.x,start.y-camera.y,start.z-camera.z);
                    stack.mulPose(new Quaternionf().rotationTo(0,0,-1,(float)v.x,(float)v.y,(float)v.z));
                    if(i==n-1&&Float.isFinite(tipScale)&&tipScale>1)stack.scale(tipScale,tipScale,tipScale);
                    stack.scale(1,1,(float)Math.min(3,Math.max(.15,len/rest[i])));
                    segment.draw(i,stack,out);
                }finally{stack.popPose();}
            }
        });
    }
    static final int LIGHT=LightTexture.FULL_BRIGHT, OVERLAY=OverlayTexture.NO_OVERLAY;
}
