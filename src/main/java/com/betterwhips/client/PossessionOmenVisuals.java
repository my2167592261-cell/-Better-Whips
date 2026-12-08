package com.betterwhips.client;

import com.betterwhips.terraria.OmenHomingMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * One-block phantasmal spheres and two-block emissive homing sprites.
 * The orb stays fully visible for 0.3s, then drifts in a deterministic random
 * direction while fading, instead of shrinking into a smaller bright core or
 * only floating upward.
 */
public final class PossessionOmenVisuals {
    private static final Map<Integer,Phantom> PHANTOMS=new HashMap<>();
    private static final Map<Integer,Bolt> BOLTS=new HashMap<>();
    private static final List<FadingTrail> FADING_TRAILS=new ArrayList<>();
    private static final int MAX_TRAIL_POINTS=21;
    private static final float PHANTOM_SIZE=1.0F;
    // The supplied sprite's transparent margin is trimmed: 16 x 62 pixels.
    private static final double BOLT_WIDTH=OmenAfterimagePath.BODY_LENGTH*16.0D/62.0D;
    private static final double GLOW_WIDTH_SCALE=3.0D;
    private static final int PHANTOM_HOLD_TICKS=6; // 0.3 seconds
    private static final int PHANTOM_FADE_TICKS=12;
    private static final int PHANTOM_LIFE=PHANTOM_HOLD_TICKS+PHANTOM_FADE_TICKS;
    private static ClientLevel lastLevel;

    private static final class Phantom {
        final Vec3 position;
        final Vec3 drift;
        int age;
        Phantom(Vec3 position,Vec3 drift){this.position=position;this.drift=drift;}
    }
    private static final class FadingTrail {
        final List<Vec3> path;
        int age;
        FadingTrail(List<Vec3> path){this.path=path;}
    }
    private static final class Bolt {
        final int targetId;
        Vec3 previous, position, direction, previousDirection;
        final ArrayDeque<Vec3> afterimages=new ArrayDeque<>();
        int age;
        Bolt(int targetId,Vec3 position){
            this.targetId=targetId;this.previous=position;this.position=position;
            this.direction=new Vec3(0.0D,1.0D,0.0D);this.previousDirection=this.direction;
        }
    }
    private PossessionOmenVisuals() {}

    private static ClientLevel current(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.level!=lastLevel){PHANTOMS.clear();BOLTS.clear();FADING_TRAILS.clear();lastLevel=mc.level;}
        return mc.level;
    }
    public static void spawnPhantom(int id,int targetId,Vec3 position){
        if(current()!=null)PHANTOMS.put(id,new Phantom(position,phantomDrift(id)));
    }
    public static void spawnBolt(int id,int targetId,Vec3 position,Vec3 initialDirection){
        if(current()==null)return;
        Bolt bolt=new Bolt(targetId,position);
        bolt.direction=initialDirection.lengthSqr()>1.0E-8D
                ?initialDirection.normalize():new Vec3(0,1,0);
        bolt.previousDirection=bolt.direction;
        BOLTS.put(id,bolt);
    }
    public static void impact(int id,Vec3 position){
        if(current()==null)return;
        Bolt bolt=BOLTS.remove(id);
        if(bolt!=null){
            List<Vec3> path=trailPoints(bolt,position,bolt.direction);
            if(path.size()>1)FADING_TRAILS.add(new FadingTrail(path));
            if(FADING_TRAILS.size()>48)FADING_TRAILS.remove(0);
        }
    }
    public static void onClientTick(TickEvent.ClientTickEvent event){
        if(event.phase!=TickEvent.Phase.END)return;
        ClientLevel level=current();
        if(level==null||Minecraft.getInstance().isPaused())return;
        PHANTOMS.values().removeIf(p->++p.age>PHANTOM_LIFE);
        FADING_TRAILS.removeIf(t->++t.age>9);
        for(Iterator<Bolt> it=BOLTS.values().iterator();it.hasNext();){
            Bolt bolt=it.next();
            if(++bolt.age>58){it.remove();continue;}
            bolt.previous=bolt.position;
            bolt.previousDirection=bolt.direction;
            bolt.afterimages.addFirst(bolt.position.subtract(bolt.direction.scale(OmenAfterimagePath.TRAIL_START_OFFSET)));
            while(bolt.afterimages.size()>MAX_TRAIL_POINTS)bolt.afterimages.removeLast();
            Entity entity=level.getEntity(bolt.targetId);
            Vec3 target=entity instanceof LivingEntity living&&living.isAlive()
                    ?living.getBoundingBox().getCenter().subtract(bolt.position)
                    :bolt.direction.scale(12.0D);
            bolt.direction=OmenHomingMotion.steer(bolt.direction,target,bolt.age);
            double speed=OmenHomingMotion.speed(bolt.age,target.length());
            bolt.position=bolt.position.add(bolt.direction.scale(speed));
        }
    }
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event){
        PHANTOMS.clear();BOLTS.clear();FADING_TRAILS.clear();lastLevel=null;
    }
    public static void onRenderLevel(RenderLevelStageEvent event){
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES
                ||ShaderCompat.isIrisShadowPass()||ShaderCompat.isShaderPackInUse())return;
        render(WhipWorldRenderSpace.pose(event),event.getCamera(),event.getPartialTick());
    }
    static boolean hasActiveEffects(){
        return !PHANTOMS.isEmpty()||!BOLTS.isEmpty()||!FADING_TRAILS.isEmpty();
    }
    static void render(PoseStack pose,Camera view,float partial){
        ClientLevel level=current();
        if(level==null||(PHANTOMS.isEmpty()&&BOLTS.isEmpty()&&FADING_TRAILS.isEmpty()))return;
        Vec3 camera=view.getPosition();
        MultiBufferSource.BufferSource buffers=Minecraft.getInstance().renderBuffers().bufferSource();

        // Halo first, then exactly ONE unlit sprite per phantom. Both use
        // POSITION_TEX_COLOR and COLOR_WRITE: no coplanar entity/emissive
        // overlay, lighting normals, or translucent depth writes.
        RenderType haloType=PossessionEmissiveRenderTypes.HALO;
        VertexConsumer phantomGlow=buffers.getBuffer(haloType);
        for(Phantom phantom:PHANTOMS.values()) drawSphereGlow(phantomGlow,pose,view,phantom,camera,partial);
        buffers.endBatch(haloType);

        RenderType frame0=PossessionEmissiveRenderTypes.FRAME_0;
        VertexConsumer first=buffers.getBuffer(frame0);
        for(Phantom phantom:PHANTOMS.values())if((phantom.age/3)%2==0)
            drawSphere(first,pose,view,phantom,camera,partial);
        buffers.endBatch(frame0);
        RenderType frame1=PossessionEmissiveRenderTypes.FRAME_1;
        VertexConsumer second=buffers.getBuffer(frame1);
        for(Phantom phantom:PHANTOMS.values())if((phantom.age/3)%2!=0)
            drawSphere(second,pose,view,phantom,camera,partial);
        buffers.endBatch(frame1);

        Matrix4f matrix=pose.last().pose();
        if(OmenBeamRenderType.ready()){
            RenderType type=OmenBeamRenderType.renderType();
            VertexConsumer beam=buffers.getBuffer(type);
            for(Bolt bolt:BOLTS.values()){
                Vec3 head=bolt.previous.lerp(bolt.position,partial);
                if(head.distanceToSqr(camera)>96.0D*96.0D)continue;
                Vec3 direction=renderDirection(bolt,partial);
                emitRibbon(beam,matrix,camera,trailPoints(bolt,head,direction),direction,1.0F);
                drawBoltSprite(beam,matrix,camera,head,direction,1.0F,true);
            }
            for(FadingTrail fading:FADING_TRAILS){
                if(fading.path.isEmpty()||fading.path.get(fading.path.size()-1).distanceToSqr(camera)>96.0D*96.0D)continue;
                float visibility=Mth.clamp((9.0F-fading.age-partial)/9.0F,0.0F,1.0F);
                if(visibility>0.0F)emitRibbon(beam,matrix,camera,fading.path,null,visibility);
            }
            buffers.endBatch(type);
        }
        RenderType boltType=PossessionEmissiveRenderTypes.BOLT;
        VertexConsumer sprite=buffers.getBuffer(boltType);
        for(Bolt bolt:BOLTS.values()){
            Vec3 head=bolt.previous.lerp(bolt.position,partial);
            if(head.distanceToSqr(camera)>96.0D*96.0D)continue;
            drawBoltSprite(sprite,matrix,camera,head,renderDirection(bolt,partial),1.0F,false);
        }
        buffers.endBatch(boltType);
        // No shrinking impact flash or miniature sprite is spawned on removal.
    }

    private static Vec3 renderDirection(Bolt bolt,float partial){
        Vec3 direction=bolt.previousDirection.lerp(bolt.direction,partial);
        return direction.lengthSqr()>1.0E-8D?direction.normalize():bolt.direction;
    }

    private static void emitRibbon(VertexConsumer output,Matrix4f matrix,Vec3 camera,
                                    List<Vec3> history,Vec3 headDirection,float visibility){
        List<Vec3> path=OmenAfterimagePath.ribbon(smoothPath(history));
        // Source pixels stay on the original-width strip. A separate wider
        // strip adds same-color optical bloom; RGB vertex flags select the pass.
        for(int layer=0;layer<2;layer++){
            boolean glow=layer==0;
            double width=BOLT_WIDTH*(glow?GLOW_WIDTH_SCALE:1.0D);
            List<OmenAfterimagePath.Section> edges=OmenAfterimagePath.sections(path,camera,width,headDirection);
            for(int i=1;i<edges.size();i++){
                OmenAfterimagePath.Section a=edges.get(i-1),b=edges.get(i);
                ribbonVertex(output,matrix,a.low().subtract(camera),a.u(),0,visibility,glow);
                ribbonVertex(output,matrix,b.low().subtract(camera),b.u(),0,visibility,glow);
                ribbonVertex(output,matrix,b.high().subtract(camera),b.u(),1,visibility,glow);
                ribbonVertex(output,matrix,a.high().subtract(camera),a.u(),1,visibility,glow);
            }
        }
        // The strip starts at the projectile CENTER. Its first block lies
        // beneath the body, so no extra connector/length extension is needed.
    }

    private static void ribbonVertex(VertexConsumer output,Matrix4f matrix,Vec3 p,
                                      float u,float v,float alpha,boolean glow){
        output.vertex(matrix,(float)p.x,(float)p.y,(float)p.z)
                .uv(u,v).color(255,glow?0:255,255,Math.round(Mth.clamp(alpha,0,1)*255)).endVertex();
    }

    private static void drawBoltSprite(VertexConsumer output,Matrix4f matrix,Vec3 camera,
                                       Vec3 front,Vec3 direction,float alpha,boolean glow){
        Vec3 axis=direction.lengthSqr()>1.0E-8D?direction.normalize():new Vec3(0,1,0);
        Vec3 side=axis.cross(camera.subtract(front));
        if(side.lengthSqr()<1.0E-8D)side=axis.cross(new Vec3(0,1,0));
        if(side.lengthSqr()<1.0E-8D)side=axis.cross(new Vec3(1,0,0));
        Vec3 across=side.normalize().scale(BOLT_WIDTH*0.5D*(glow?GLOW_WIDTH_SCALE:1.0D));
        Vec3 along=axis.scale(OmenAfterimagePath.BODY_LENGTH*0.5D);
        // The collision position is the FRONT, so the white tip never leads
        // the actual projectile by one block. The sprite extends backward.
        Vec3 relative=front.subtract(along).subtract(camera);
        // Original texture points upward: v=0 is the forward/white tip.
        if(glow){
            boltVertex(output,matrix,relative.subtract(along).subtract(across),0,1,alpha,true);
            boltVertex(output,matrix,relative.subtract(along).add(across),1,1,alpha,true);
            boltVertex(output,matrix,relative.add(along).add(across),1,0,alpha,true);
            boltVertex(output,matrix,relative.add(along).subtract(across),0,0,alpha,true);
        }else{
            // Shared slice boundaries interpolate opacity continuously over
            // the ENTIRE white forward region, rather than a solid white cap.
            Vec3 tip=front.subtract(camera);
            for(int i=0;i<16;i++){
                float v0=i/16.0F,v1=(i+1)/16.0F;
                Vec3 c0=tip.subtract(axis.scale(OmenAfterimagePath.BODY_LENGTH*v0));
                Vec3 c1=tip.subtract(axis.scale(OmenAfterimagePath.BODY_LENGTH*v1));
                float a0=alpha*smooth(v0/0.55F),a1=alpha*smooth(v1/0.55F);
                boltVertex(output,matrix,c1.subtract(across),0,v1,a1,false);
                boltVertex(output,matrix,c1.add(across),1,v1,a1,false);
                boltVertex(output,matrix,c0.add(across),1,v0,a0,false);
                boltVertex(output,matrix,c0.subtract(across),0,v0,a0,false);
            }
        }
    }

    private static void boltVertex(VertexConsumer output,Matrix4f matrix,Vec3 point,
                                   float u,float v,float alpha,boolean glow){
        output.vertex(matrix,(float)point.x,(float)point.y,(float)point.z)
                .uv(u,v).color(glow?0:255,255,255,Math.round(Mth.clamp(alpha,0,1)*255)).endVertex();
    }

    private static Vec3 phantomDrift(int id){
        long seed=((long)id*0x9E3779B97F4A7C15L)^0xD1B54A32D192ED03L;
        seed^=(seed>>>30); seed*=0xBF58476D1CE4E5B9L;
        seed^=(seed>>>27); seed*=0x94D049BB133111EBL;
        seed^=(seed>>>31);
        double x=(((seed      )&1023L)/511.5D)-1.0D;
        double y=((((seed>>10)&1023L)/511.5D)-1.0D)*0.75D;
        double z=((((seed>>20)&1023L)/511.5D)-1.0D);
        Vec3 v=new Vec3(x,y,z);
        if(v.lengthSqr()<1.0E-5D)v=new Vec3(0.4D,0.3D,0.2D);
        return v.normalize();
    }

    private static List<Vec3> trailPoints(Bolt bolt,Vec3 head,Vec3 direction){
        Vec3 center=head.subtract(direction.scale(OmenAfterimagePath.TRAIL_START_OFFSET));
        List<Vec3> path=new ArrayList<>(bolt.afterimages.size()+1);
        for(Iterator<Vec3> it=bolt.afterimages.descendingIterator();it.hasNext();)path.add(it.next());
        if(path.isEmpty()||path.get(path.size()-1).distanceToSqr(center)>1.0E-8D)path.add(center);
        return path;
    }

    private static List<Vec3> smoothPath(List<Vec3> control){
        if(control.size()<3)return control;
        List<Vec3> points=new ArrayList<>((control.size()-1)*16+1);
        points.add(control.get(0));
        for(int i=0;i<control.size()-1;i++){
            Vec3 p0=control.get(Math.max(0,i-1)),p1=control.get(i);
            Vec3 p2=control.get(i+1),p3=control.get(Math.min(control.size()-1,i+2));
            double span=p2.distanceTo(p1);
            Vec3 v1=p2.subtract(p0).scale(0.5D),v2=p3.subtract(p1).scale(0.5D);
            if(v1.length()>span*1.25D)v1=v1.normalize().scale(span*1.25D);
            if(v2.length()>span*1.25D)v2=v2.normalize().scale(span*1.25D);
            int samples=Math.max(4,Math.min(24,(int)Math.ceil(span/0.08D)));
            for(int j=1;j<=samples;j++){
                double t=j/(double)samples,t2=t*t,t3=t2*t;
                points.add(p1.scale(2*t3-3*t2+1).add(v1.scale(t3-2*t2+t))
                        .add(p2.scale(-2*t3+3*t2)).add(v2.scale(t3-t2)));
            }
        }
        return points;
    }

    private static Vec3 phantomPosition(Phantom phantom,float age){
        if(age<=PHANTOM_HOLD_TICKS) return phantom.position;
        float driftAge=age-PHANTOM_HOLD_TICKS;
        double distance=0.035D*driftAge+0.010D*driftAge*driftAge;
        return phantom.position.add(phantom.drift.scale(distance));
    }

    private static float phantomAlpha(float age){
        if(age<=PHANTOM_HOLD_TICKS) return 1.0F;
        float fade=(age-PHANTOM_HOLD_TICKS)/(float)PHANTOM_FADE_TICKS;
        return 1.0F-smooth(fade);
    }

    /** Radial halo, additive and soft: only one featureless glow surrounds the sprite. */
    private static void drawSphereGlow(VertexConsumer vc,PoseStack pose,Camera view,
                                       Phantom phantom,Vec3 camera,float partial){
        float age=phantom.age+partial;
        float alpha=phantomAlpha(age);
        if(alpha<=0.0F)return;
        Vec3 position=phantomPosition(phantom,age);
        if(position.distanceToSqr(camera)>96*96)return;
        drawGlowBillboard(vc,pose,view,position,camera,PHANTOM_SIZE*1.56F,35,255,110,Math.round(alpha*alpha*alpha*70.0F));
    }

    private static void drawGlowBillboard(VertexConsumer vc,PoseStack pose,Camera view,
                                          Vec3 position,Vec3 camera,float size,
                                          int red,int green,int blue,int alpha){
        pose.pushPose();
        pose.translate(position.x-camera.x,position.y-camera.y,position.z-camera.z);
        pose.mulPose(view.rotation());
        float half=size*0.5F;
        Matrix4f matrix=pose.last().pose();
        glowVertex(vc,matrix,-half,-half,0.0F,1.0F,red,green,blue,alpha);
        glowVertex(vc,matrix, half,-half,1.0F,1.0F,red,green,blue,alpha);
        glowVertex(vc,matrix, half, half,1.0F,0.0F,red,green,blue,alpha);
        glowVertex(vc,matrix,-half, half,0.0F,0.0F,red,green,blue,alpha);
        pose.popPose();
    }

    private static void glowVertex(VertexConsumer vc,Matrix4f matrix,float x,float y,
                                   float u,float v,int red,int green,int blue,int alpha){
        vc.vertex(matrix,x,y,0.0F).uv(u,v).color(red,green,blue,alpha).endVertex();
    }

    private static void drawSphere(VertexConsumer vc,PoseStack pose,Camera view,
                                   Phantom phantom,Vec3 camera,float partial){
        float age=phantom.age+partial;
        float alpha=phantomAlpha(age);
        if(alpha<=0.0F)return;
        Vec3 position=phantomPosition(phantom,age);
        if(position.distanceToSqr(camera)>96*96)return;
        // Keep the original GIF frame crisp and opaque during the hold.
        // Standard alpha blending preserves its dark green center details.
        drawGlowBillboard(vc,pose,view,position,camera,PHANTOM_SIZE,255,255,255,Math.round(alpha*255));
    }
    private static float smooth(float v) {
        v = Mth.clamp(v, 0.0F, 1.0F);
        return v * v * (3.0F - 2.0F * v);
    }
}
