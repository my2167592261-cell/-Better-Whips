package com.betterwhips.client;

import com.betterwhips.terraria.TerrariaWhipMotion;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TerrariaWhipGeometry {
    private static final float MODEL_UNIT=1.0F/16.0F;
    private static final int POSSESSION_SEGMENT_COUNT=45;
    private static final double DARK_BLADE_FRACTION=2.0D/3.0D;
    private static final float DARK_CORD_RADIUS=0.025F;
    private static final RenderType DARK_RENDER=RenderType.entityCutoutNoCull(new ResourceLocation("better_whips","textures/item/dark_harvest.png"));
    private static final RenderType POSSESSION_RENDER=RenderType.entityCutoutNoCull(new ResourceLocation("better_whips","textures/item/possession.png"));
    // A texture-mask pass lights up cyan areas only, without brightening
    // the dark handle or modifying the ordinary daylight shading.
    private static final RenderType POSSESSION_EMISSIVE_RENDER=CrystalSpectralRenderType.createShell(
            "better_whips_possession_emissive_color_only",
            new ResourceLocation("better_whips","textures/item/possession_emissive.png"));
    private static final int EMISSIVE_LIGHT=0x00F000F0;
    // Entity translucent writes depth even at almost-zero alpha and can punch holes in
    // particles, entities and later passes. Render only color for first-person Possession.
    private static final RenderType POSSESSION_FIRST_PERSON_RENDER=CrystalSpectralRenderType.createShell(
            "better_whips_possession_first_person_color_only",
            new ResourceLocation("better_whips","textures/item/possession.png"));
    // If visually invisible, omit geometry completely (not even a depth-tested draw).
    private static final int POSSESSION_SKIP_ALPHA=25;
    private static final RenderType DARK_CORD_RENDER=RenderType.entityCutoutNoCull(new ResourceLocation("better_whips","textures/entity/dark_harvest_cord.png"));
    private static final Pattern DARK_SEGMENT=Pattern.compile("whip_segment_(\\d{2})");
    private static final Pattern POSSESSION_SEGMENT=Pattern.compile("v(\\d{2})_whip_segment_(\\d{2})");
    private static final Pattern POSSESSION_TIP=Pattern.compile("v(\\d{2})_whip_tip");
    static final TerrariaWhipGeometry INSTANCE=load();
    static TerrariaWhipGeometry renderModel(TerrariaWhipMotion.Kind kind) {
        return INSTANCE;
    }

    private final List<MeshPart> darkHandle;
    private final List<MeshPart> possessionHandle;
    private final List<List<MeshPart>> darkSegments;
    private final List<MeshPart> darkTip;
    private final List<List<List<MeshPart>>> possessionSegments;
    private final List<List<MeshPart>> possessionTips;
    // Render-thread scratch storage. Both passes consume it immediately before
    // the next lash replaces it; no per-frame vertex arrays are allocated.
    private final LashBuffer possessionBuffer;

    private TerrariaWhipGeometry(List<MeshPart> darkHandle,List<List<MeshPart>> darkSegments,
                                 List<MeshPart> darkTip,List<List<List<MeshPart>>> possessionSegments,
                                 List<List<MeshPart>> possessionTips, List<MeshPart> possessionHandle){
        this.darkHandle=darkHandle;
        this.possessionHandle=possessionHandle;
        this.darkSegments=darkSegments;
        this.darkTip=darkTip;
        this.possessionSegments=possessionSegments;
        this.possessionTips=possessionTips;
        int maxVertices=0;
        for(int v=0;v<possessionSegments.size();v++){
            int vertices=0;
            for(List<MeshPart> segment:possessionSegments.get(v))
                for(MeshPart part:segment)vertices+=part.vertexCount(1);
            for(MeshPart part:possessionTips.get(v))vertices+=part.vertexCount(1);
            maxVertices=Math.max(maxVertices,vertices);
        }
        this.possessionBuffer=new LashBuffer(maxVertices);
    }

    static RenderType mainType(TerrariaWhipMotion.Kind kind){
        return kind==TerrariaWhipMotion.Kind.DARK_HARVEST?DARK_RENDER:POSSESSION_RENDER;
    }


    static RenderType firstPersonPossessionType(){return POSSESSION_FIRST_PERSON_RENDER;}
    static RenderType possessionEmissiveType(){return POSSESSION_EMISSIVE_RENDER;}

    static RenderType cordType(){return DARK_CORD_RENDER;}

    void renderDarkHandle(PoseStack stack,MultiBufferSource source,int light,int overlay){
        VertexConsumer consumer=source.getBuffer(DARK_RENDER);
        for(MeshPart part:darkHandle)part.render(0,stack,consumer,light,overlay);
    }

    void renderWorldDarkHandle(Vec3 root,Vec3 direction,PoseStack stack,MultiBufferSource source,
                               Vec3 camera,int light,int overlay){
        if(direction.lengthSqr()<1.0E-8D)return;
        Vec3 axis=direction.normalize();
        stack.pushPose();
        stack.translate(root.x-camera.x,root.y-camera.y,root.z-camera.z);
        stack.mulPose(new Quaternionf().rotationTo(0,0,-1,(float)axis.x,(float)axis.y,(float)axis.z));
        renderDarkHandle(stack,source,light,overlay);
        stack.popPose();
    }

    void renderLash(TerrariaWhipMotion.Kind kind,int variant,Vec3[] points,Vec3 attackAim,PoseStack stack,
                    MultiBufferSource source,Vec3 camera,int light,int overlay){
        renderLash(kind,variant,points,attackAim,stack,source,camera,light,overlay,null,Vec3.ZERO);
    }

    void renderLash(TerrariaWhipMotion.Kind kind,int variant,Vec3[] points,Vec3 attackAim,PoseStack stack,
                    MultiBufferSource source,Vec3 camera,int light,int overlay,
                    Camera firstPersonCamera,Vec3 viewDirection){
        if(points==null||points.length<2)return;
        Vec3 planeNormal=kind==TerrariaWhipMotion.Kind.DARK_HARVEST
                ?darkPlaneNormal(attackAim):sweepPlaneNormal(points);
        if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
            VertexConsumer consumer=source.getBuffer(DARK_RENDER);
            int count=darkSegments.size();
            double[] arc=arcLengths(points);
            for(int i=0;i<count;i++){
                double a=i/(double)(count+1);
                double b=(i+DARK_BLADE_FRACTION)/(double)(count+1);
                Vec3 start=along(points,arc,a),end=along(points,arc,b);
                double scale=Math.max(1.0E-4,start.distanceTo(end))/(7.0*MODEL_UNIT);
                renderDynamic(darkSegments.get(i),0,start,end,planeNormal,stack,consumer,camera,light,overlay,scale);
            }
            Vec3 end=points[points.length-1];
            Vec3 tipTangent=darkTipTangent(points,attackAim);
            Vec3 tipOutward=darkTipOutward(points,tipTangent,planeNormal);
            renderDarkTip(end,tipTangent,tipOutward,stack,consumer,camera,light,overlay);
            VertexConsumer cords=source.getBuffer(DARK_CORD_RENDER);
            for(int i=0;i<count;i++){
                Vec3 cordStart=along(points,arc,(i+DARK_BLADE_FRACTION)/(count+1.0));
                Vec3 cordEnd=i==count-1?end:along(points,arc,(i+1.0)/(count+1.0));
                renderDarkCord(cordStart,cordEnd,stack,cords,camera,light,overlay);
            }
            return;
        }
        int v=Math.max(0,Math.min(2,variant));
        List<List<MeshPart>> segments=possessionSegments.get(v);
        int count=Math.min(POSSESSION_SEGMENT_COUNT,segments.size());
        Vec3[] modelPoints=resampleByArc(points,count);
        preparePossession(v,segments,count,modelPoints,planeNormal,stack,camera,
                firstPersonCamera,viewDirection);
        // Two complete passes are important for MultiBufferSource.BufferSource:
        // switching RenderType while retaining a previously returned VertexConsumer
        // can flush/reuse the same backing BufferBuilder.
        if(possessionBuffer.isEmpty())return;
        RenderType base=firstPersonCamera==null?POSSESSION_RENDER:POSSESSION_FIRST_PERSON_RENDER;
        possessionBuffer.render(source.getBuffer(base),light,overlay);
        possessionBuffer.render(source.getBuffer(POSSESSION_EMISSIVE_RENDER),EMISSIVE_LIGHT,overlay);
    }

    // Solid geometry only; do not touch the shared possession vertex cache or glow render type.
    void renderShadowLash(TerrariaWhipMotion.Kind kind,int variant,Vec3[] points,Vec3 aim,PoseStack stack,
                          MultiBufferSource source,Vec3 camera,int light,int overlay){
        if(points==null||points.length<2)return;
        if(kind==TerrariaWhipMotion.Kind.DARK_HARVEST){
            renderLash(kind,variant,points,aim,stack,source,camera,light,overlay);return;
        }
        int v=Math.max(0,Math.min(2,variant));
        List<List<MeshPart>> segments=possessionSegments.get(v);
        int count=Math.min(POSSESSION_SEGMENT_COUNT,segments.size());if(count<=0)return;
        Vec3[] p=resampleByArc(points,count);Vec3 normal=sweepPlaneNormal(points);
        VertexConsumer out=source.getBuffer(POSSESSION_RENDER);
        for(int i=0;i<count;i++)renderDynamic(segments.get(i),1,p[i],p[i+1],normal,stack,out,camera,light,overlay,
                Math.max(1e-4,p[i].distanceTo(p[i+1]))/((16.0/3.0)*MODEL_UNIT));
        Vec3 tip=p[count],direction=tip.subtract(p[count-1]);if(direction.lengthSqr()>1e-10)
            renderDynamic(possessionTips.get(v),1,tip,tip.add(direction),normal,stack,out,camera,light,overlay,1);
    }

    private void preparePossession(int variant,List<List<MeshPart>> segments,int count,
                                      Vec3[] modelPoints,Vec3 planeNormal,PoseStack stack,
                                      Vec3 camera,Camera firstPersonCamera,Vec3 viewDirection){
        possessionBuffer.clear();
        for(int i=0;i<count;i++){
            Vec3 start=modelPoints[i],end=modelPoints[i+1];
            double scale=Math.max(1.0E-4,start.distanceTo(end))/((16.0/3.0)*MODEL_UNIT);
            int alpha=firstPersonCamera==null?255:firstPersonAlpha(start,end,firstPersonCamera,viewDirection);
            if(firstPersonCamera==null||alpha>POSSESSION_SKIP_ALPHA){
                preparePossessionPart(segments.get(i),start,end.subtract(start),planeNormal,
                        stack,camera,scale,alpha);
            }
        }
        if(count>0){
            Vec3 direction=modelPoints[count].subtract(modelPoints[count-1]);
            int alpha=firstPersonCamera==null?255:firstPersonAlpha(modelPoints[count-1],
                    modelPoints[count],firstPersonCamera,viewDirection);
            if(firstPersonCamera==null||alpha>POSSESSION_SKIP_ALPHA){
                preparePossessionPart(possessionTips.get(variant),modelPoints[count],direction,
                        planeNormal,stack,camera,1.0D,alpha);
            }
        }
    }

    // Possession only. Widen the almost-invisible crosshair cone beyond the
    // original Lightning Whip's 30/45-degree fade without changing that whip.
    private static final double POSSESSION_HIDDEN_ANGLE=Math.toRadians(50.0D);
    private static final double POSSESSION_VISIBLE_ANGLE=Math.toRadians(70.0D);

    private static int firstPersonAlpha(Vec3 start,Vec3 end,Camera camera,Vec3 viewDirection){
        Vec3 midpoint=start.add(end).scale(0.5D);
        float visibility=Math.min(LightningWhipPhysics.firstPersonLightningVisibility(start,camera,viewDirection),
                Math.min(LightningWhipPhysics.firstPersonLightningVisibility(midpoint,camera,viewDirection),
                        LightningWhipPhysics.firstPersonLightningVisibility(end,camera,viewDirection)));
        float coneVisibility=Math.min(possessionConeVisibility(start,camera,viewDirection),
                Math.min(possessionConeVisibility(midpoint,camera,viewDirection),
                        possessionConeVisibility(end,camera,viewDirection)));
        float possessionVisibility=0.01F+0.99F*Math.min(coneVisibility,
                Math.max(0.0F,Math.min(1.0F,(visibility-0.10F)/0.90F)));
        return Math.max(0,Math.min(255,Math.round(255.0F*possessionVisibility)));
    }

    private static float possessionConeVisibility(Vec3 point,Camera camera,Vec3 viewDirection){
        Vec3 offset=point.subtract(camera.getPosition());
        if(offset.lengthSqr()<1.0E-10D)return 0.0F;
        if(viewDirection==null||viewDirection.lengthSqr()<1.0E-10D)return 1.0F;
        double cosine=Math.max(-1.0D,Math.min(1.0D,
                offset.normalize().dot(viewDirection.normalize())));
        double angle=Math.acos(cosine);
        if(angle<=POSSESSION_HIDDEN_ANGLE)return 0.0F;
        if(angle>=POSSESSION_VISIBLE_ANGLE)return 1.0F;
        float t=(float)((angle-POSSESSION_HIDDEN_ANGLE)/
                (POSSESSION_VISIBLE_ANGLE-POSSESSION_HIDDEN_ANGLE));
        return t*t*(3.0F-2.0F*t);
    }

    private static Vec3[] resampleByArc(Vec3[] source,int segments){
        Vec3[] out=new Vec3[segments+1];
        out[0]=source[0];
        double[] lengths=new double[source.length];
        for(int i=1;i<source.length;i++)lengths[i]=lengths[i-1]+source[i].distanceTo(source[i-1]);
        double total=lengths[source.length-1];
        if(total<1.0E-9){
            for(int i=1;i<=segments;i++)out[i]=source[source.length-1];
            return out;
        }
        int index=1;
        for(int i=1;i<segments;i++){
            double target=total*i/segments;
            while(index<source.length-1 && lengths[index]<target)index++;
            double section=Math.max(1.0E-9,lengths[index]-lengths[index-1]);
            out[i]=source[index-1].lerp(source[index],Math.max(0,Math.min(1,(target-lengths[index-1])/section)));
        }
        out[segments]=source[source.length-1];
        return out;
    }

    private static void renderDarkCord(Vec3 start,Vec3 end,PoseStack stack,VertexConsumer consumer,
                                       Vec3 camera,int light,int overlay){
        Vec3 chord=end.subtract(start);
        double length=chord.length();
        if(length<1.0E-5)return;
        float r=DARK_CORD_RADIUS;
        float z=-(float)length;
        stack.pushPose();
        stack.translate(start.x-camera.x,start.y-camera.y,start.z-camera.z);
        stack.mulPose(new Quaternionf().rotationTo(0,0,-1,
                (float)(chord.x/length),(float)(chord.y/length),(float)(chord.z/length)));
        cordQuad(stack,consumer,light,overlay, r,-r,0, r,r,0, r,r,z, r,-r,z, 1,0,0);
        cordQuad(stack,consumer,light,overlay,-r,r,0,-r,-r,0,-r,-r,z,-r,r,z,-1,0,0);
        cordQuad(stack,consumer,light,overlay, r,r,0,-r,r,0,-r,r,z, r,r,z,0,1,0);
        cordQuad(stack,consumer,light,overlay,-r,-r,0, r,-r,0, r,-r,z,-r,-r,z,0,-1,0);
        cordQuad(stack,consumer,light,overlay,-r,-r,0,-r,r,0, r,r,0, r,-r,0,0,0,1);
        cordQuad(stack,consumer,light,overlay, r,-r,z, r,r,z,-r,r,z,-r,-r,z,0,0,-1);
        stack.popPose();
    }

    private static void cordQuad(PoseStack stack,VertexConsumer consumer,int light,int overlay,
                                 float ax,float ay,float az,float bx,float by,float bz,
                                 float cx,float cy,float cz,float dx,float dy,float dz,
                                 float nx,float ny,float nz){
        PoseStack.Pose pose=stack.last();
        cordVertex(pose,consumer,light,overlay,ax,ay,az,0,0,nx,ny,nz);
        cordVertex(pose,consumer,light,overlay,bx,by,bz,1,0,nx,ny,nz);
        cordVertex(pose,consumer,light,overlay,cx,cy,cz,1,1,nx,ny,nz);
        cordVertex(pose,consumer,light,overlay,dx,dy,dz,0,1,nx,ny,nz);
    }

    private static void cordVertex(PoseStack.Pose pose,VertexConsumer consumer,int light,int overlay,
                                   float x,float y,float z,float u,float v,float nx,float ny,float nz){
        consumer.vertex(pose.pose(),x,y,z).color(255,255,255,255)
                .uv(u,v).overlayCoords(overlay).uv2(light).normal(pose.normal(),nx,ny,nz).endVertex();
    }

    private static double[] arcLengths(Vec3[] points){
        double[] arc=new double[points.length];
        for(int i=1;i<points.length;i++)arc[i]=arc[i-1]+points[i].distanceTo(points[i-1]);
        return arc;
    }

    private static Vec3 along(Vec3[] points,double[] arc,double fraction){
        if(fraction<=0)return points[0];
        if(fraction>=1)return points[points.length-1];
        double target=arc[arc.length-1]*fraction;
        for(int i=1;i<arc.length;i++)if(arc[i]>=target){
            double span=Math.max(1.0E-9,arc[i]-arc[i-1]);
            return points[i-1].lerp(points[i],(target-arc[i-1])/span);
        }
        return points[points.length-1];
    }

    private static Vec3 darkPlaneNormal(Vec3 aim){
        if(aim==null||aim.lengthSqr()<1.0E-9D)return new Vec3(1.0D,0.0D,0.0D);
        Vec3 normal=new Vec3(aim.z,0.0D,-aim.x);
        return normal.lengthSqr()<1.0E-9D
                ?new Vec3(1.0D,0.0D,0.0D):normal.normalize();
    }

    static Vec3 darkTipTangent(Vec3[] points,Vec3 aim){
        if(points!=null){
            for(int i=points.length-1;i>0;i--){
                Vec3 direction=points[i].subtract(points[i-1]);
                if(direction.lengthSqr()>1.0E-9D)return direction.normalize();
            }
        }
        return aim!=null&&aim.lengthSqr()>1.0E-9D?aim.normalize():new Vec3(0.0D,0.0D,-1.0D);
    }

    static Vec3 darkTipOutward(Vec3[] points,Vec3 aim){
        Vec3 tangent=darkTipTangent(points,aim);
        return darkTipOutward(points,tangent,darkPlaneNormal(aim));
    }

    private static Vec3 darkTipOutward(Vec3[] points,Vec3 tangent,Vec3 planeNormal){
        Vec3 outward=tangent.cross(planeNormal);
        if(outward.lengthSqr()>1.0E-9D)return outward.normalize();
        Vec3 alternative=tangent.cross(new Vec3(0.0D,1.0D,0.0D));
        return alternative.lengthSqr()>1.0E-9D?alternative.normalize():new Vec3(1.0D,0.0D,0.0D);
    }

    private void renderDarkTip(Vec3 anchor,Vec3 tangent,Vec3 outward,
                               PoseStack stack,VertexConsumer consumer,Vec3 camera,int light,int overlay){
        stack.pushPose();
        stack.translate(anchor.x-camera.x,anchor.y-camera.y,anchor.z-camera.z);
        stack.mulPose(outwardBladeRotation(tangent,outward));
        for(MeshPart part:darkTip)part.render(0,stack,consumer,light,overlay);
        stack.popPose();
    }

    private static Quaternionf outwardBladeRotation(Vec3 tangent,Vec3 outward){
        Vec3 direction=tangent.normalize();
        Quaternionf base=new Quaternionf().rotationTo(0,0,-1,
                (float)direction.x,(float)direction.y,(float)direction.z);
        Vec3 projected=outward.subtract(direction.scale(outward.dot(direction)));
        if(projected.lengthSqr()<1.0E-9D)return base;
        Vector3f target=projected.normalize().toVector3f();
        Vector3f current=new Vector3f(1,0,0).rotate(base);
        float sin=(float)direction.dot(new Vec3(current.x,current.y,current.z)
                .cross(new Vec3(target.x,target.y,target.z)));
        float cos=current.dot(target);
        float roll=(float)Math.atan2(sin,cos);
        return new Quaternionf().fromAxisAngleRad((float)direction.x,(float)direction.y,
                (float)direction.z,roll).mul(base);
    }

    private static Vec3 sweepPlaneNormal(Vec3[] points){
        Vec3 origin=points[0];
        Vec3 longest=Vec3.ZERO;
        for(int i=1;i<points.length;i++){
            Vec3 radius=points[i].subtract(origin);
            if(radius.lengthSqr()>longest.lengthSqr())longest=radius;
        }
        Vec3 best=Vec3.ZERO;
        for(int i=1;i<points.length;i++){
            Vec3 normal=longest.cross(points[i].subtract(origin));
            if(normal.lengthSqr()>best.lengthSqr())best=normal;
        }
        if(best.lengthSqr()<1.0E-7){
            Vec3 tangent=points[points.length-1].subtract(origin);
            best=tangent.cross(new Vec3(0,1,0));
            if(best.lengthSqr()<1.0E-7)best=tangent.cross(new Vec3(1,0,0));
        }
        return best.lengthSqr()<1.0E-9?new Vec3(0,1,0):best.normalize();
    }

    private static Quaternionf bladeRotation(Vec3 tangent,Vec3 planeNormal){
        Vec3 direction=tangent.normalize();
        Quaternionf base=new Quaternionf().rotationTo(0,0,-1,
                (float)direction.x,(float)direction.y,(float)direction.z);
        Vec3 projected=planeNormal.subtract(direction.scale(planeNormal.dot(direction)));
        if(projected.lengthSqr()<1.0E-9)return base;
        Vector3f target=projected.normalize().toVector3f();
        Vector3f current=new Vector3f(0,1,0).rotate(base);
        float sin=(float)direction.dot(new Vec3(current.x,current.y,current.z)
                .cross(new Vec3(target.x,target.y,target.z)));
        float cos=current.dot(target);
        float roll=(float)Math.atan2(sin,cos);
        return new Quaternionf().fromAxisAngleRad((float)direction.x,(float)direction.y,
                (float)direction.z,roll).mul(base);
    }

    private static void renderDynamic(List<MeshPart> parts,int texture,Vec3 start,Vec3 end,Vec3 planeNormal,
                                      PoseStack stack,VertexConsumer consumer,Vec3 camera,
                                      int light,int overlay,double zScale){
        renderDynamic(parts,texture,start,end,planeNormal,stack,consumer,camera,light,overlay,zScale,255);
    }

    private static void renderDynamic(List<MeshPart> parts,int texture,Vec3 start,Vec3 end,Vec3 planeNormal,
                                      PoseStack stack,VertexConsumer consumer,Vec3 camera,
                                      int light,int overlay,double zScale,int alpha){
        Vec3 chord=end.subtract(start);
        if(chord.lengthSqr()<1.0E-10)return;
        stack.pushPose();
        stack.translate(start.x-camera.x,start.y-camera.y,start.z-camera.z);
        stack.mulPose(bladeRotation(chord,planeNormal));
        stack.scale(1.0F,1.0F,(float)zScale);
        for(MeshPart part:parts)part.render(texture,stack,consumer,light,overlay,alpha);
        stack.popPose();
    }

    private void preparePossessionPart(List<MeshPart> parts,Vec3 anchor,Vec3 direction,Vec3 planeNormal,
                                      PoseStack stack,Vec3 camera,double zScale,int alpha){
        if(direction.lengthSqr()<1.0E-10)return;
        stack.pushPose();
        stack.translate(anchor.x-camera.x,anchor.y-camera.y,anchor.z-camera.z);
        stack.mulPose(bladeRotation(direction,planeNormal));
        stack.scale(1.0F,1.0F,(float)zScale);
        for(MeshPart part:parts)possessionBuffer.append(part,stack.last(),alpha);
        stack.popPose();
    }

    private static TerrariaWhipGeometry load(){
        ModelData dark=readModel("/assets/better_whips/models/entity/dark_harvest.bbmodel",1,14,true);
        ModelData possession=readModel("/assets/better_whips/models/entity/possession.bbmodel",3,POSSESSION_SEGMENT_COUNT,false);
        return new TerrariaWhipGeometry(dark.handle,dark.segments.get(0),dark.tips.get(0),
                possession.segments,possession.tips,List.of());
    }

    private TerrariaWhipGeometry withBlockModel(String resource, boolean dark) {
        ModelData model = readModel(resource, dark ? 1 : 3, dark ? 14 : POSSESSION_SEGMENT_COUNT, dark);
        if (dark) {
            return new TerrariaWhipGeometry(model.handle, model.segments.get(0), model.tips.get(0),
                    possessionSegments, possessionTips, possessionHandle);
        }
        if (model.handle.isEmpty()) {
            throw new IllegalStateException("Missing Possession block handle");
        }
        return new TerrariaWhipGeometry(darkHandle, darkSegments, darkTip,
                model.segments, model.tips, model.handle);
    }

    void renderBlockHand(TerrariaWhipMotion.Kind kind, PoseStack stack, MultiBufferSource source,
                         int light, int overlay, boolean idle) {
        renderBlockHand(kind,stack,source,light,overlay,idle,true);
    }
    void renderBlockHand(TerrariaWhipMotion.Kind kind, PoseStack stack, MultiBufferSource source,
                         int light, int overlay, boolean idle,boolean glowPass) {
        boolean dark = kind == TerrariaWhipMotion.Kind.DARK_HARVEST;
        List<MeshPart> handle = dark ? darkHandle : possessionHandle;
        int texture = dark ? 0 : 1;
        stack.pushPose();
        try {
            stack.translate(0.5D, dark ? 0.36D : 0.60D, 0.5D);
            stack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(90.0F));
            VertexConsumer out = source.getBuffer(mainType(kind));
            for (MeshPart part : handle) {
                part.render(texture, stack, out, light, overlay);
            }
            if (idle) {
                List<List<MeshPart>> parts = dark ? darkSegments : possessionSegments.get(1);
                List<MeshPart> tip = dark ? darkTip : possessionTips.get(1);
                double rootZ = dark ? -0.75D : 0.0D;
                Vec3[] bend = {
                        new Vec3(0.0D, 0.0D, rootZ), new Vec3(0.15D, 0.0D, rootZ - 0.14D),
                        new Vec3(0.27D, 0.0D, rootZ - 0.05D), new Vec3(0.25D, 0.0D, rootZ + 0.12D)
                };
                Vec3 normal = new Vec3(0.0D, 1.0D, 0.0D);
                for (int i = 0; i < bend.length - 1; i++) {
                    double nominal = dark ? 7.0D / 16.0D : 1.0D / 3.0D;
                    renderDynamic(parts.get(i), texture, bend[i], bend[i + 1], normal, stack, out,
                            Vec3.ZERO, light, overlay, bend[i].distanceTo(bend[i + 1]) / nominal);
                }
                stack.pushPose();
                Vec3 tipStart = bend[bend.length - 1];
                try {
                    stack.translate(tipStart.x, tipStart.y, tipStart.z);
                    stack.mulPose(bladeRotation(tipStart.subtract(bend[bend.length - 2]), normal));
                    stack.scale(0.42F, 0.42F, 0.42F);
                    for (MeshPart part : tip) {
                        part.render(texture, stack, out, light, overlay);
                    }
                } finally {
                    stack.popPose();
                }
            }
            if (!dark && glowPass) {
                VertexConsumer glow = source.getBuffer(POSSESSION_EMISSIVE_RENDER);
                for (MeshPart part : handle) {
                    part.render(texture, stack, glow, EMISSIVE_LIGHT, overlay);
                }
            }
        } finally {
            stack.popPose();
        }
    }

    private static ModelData readModel(String resource,int variants,int segments,boolean dark){
        try(var stream=TerrariaWhipGeometry.class.getResourceAsStream(resource)){
            if(stream==null)throw new IllegalStateException("Missing model "+resource);
            JsonObject root=JsonParser.parseReader(new InputStreamReader(stream,StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject resolution=root.getAsJsonObject("resolution");
            float textureWidth=resolution.get("width").getAsFloat();
            float textureHeight=resolution.get("height").getAsFloat();
            Map<String,GroupInfo> groups=new HashMap<>();
            for(JsonElement raw:root.getAsJsonArray("groups")){
                JsonObject group=raw.getAsJsonObject();
                groups.put(group.get("uuid").getAsString(),new GroupInfo(group.get("name").getAsString(),vec(group.getAsJsonArray("origin"))));
            }
            Map<String,GroupInfo> elementGroups=new HashMap<>();
            for(JsonElement node:root.getAsJsonArray("outliner"))mapOutliner(node,null,groups,elementGroups);
            List<MeshPart> handle=new ArrayList<>();
            List<List<List<MeshPart>>> byVariant=new ArrayList<>();
            List<List<MeshPart>> tips=new ArrayList<>();
            for(int v=0;v<variants;v++){
                List<List<MeshPart>> list=new ArrayList<>();
                for(int i=0;i<segments;i++)list.add(new ArrayList<>());
                byVariant.add(list);
                tips.add(new ArrayList<>());
            }
            for(JsonElement raw:root.getAsJsonArray("elements")){
                JsonObject element=raw.getAsJsonObject();
                GroupInfo group=elementGroups.get(element.get("uuid").getAsString());
                if(group==null)continue;
                MeshPart part = switch (element.get("type").getAsString()) {
                    case "mesh" -> readMesh(element,group.origin,textureWidth,textureHeight);
                    case "cube" -> readCube(element,group.origin,textureWidth,textureHeight);
                    default -> null;
                };
                if (part == null) continue;
                String name=group.name;
                if("whip_handle".equals(name)){
                    handle.add(part);
                    continue;
                }
                if(dark){
                    Matcher matcher=DARK_SEGMENT.matcher(name);
                    if(matcher.matches()){
                        int index=Integer.parseInt(matcher.group(1))-1;
                        if(index>=0&&index<segments)byVariant.get(0).get(index).add(part);
                    }else if("whip_tip".equals(name))tips.get(0).add(part);
                    continue;
                }
                Matcher matcher=POSSESSION_SEGMENT.matcher(name);
                if(matcher.matches()){
                    int variant=Integer.parseInt(matcher.group(1))-1;
                    int index=Integer.parseInt(matcher.group(2))-1;
                    if(variant>=0&&variant<variants&&index>=0&&index<segments)byVariant.get(variant).get(index).add(part);
                    continue;
                }
                Matcher tip=POSSESSION_TIP.matcher(name);
                if(tip.matches()){
                    int variant=Integer.parseInt(tip.group(1))-1;
                    if(variant>=0&&variant<variants)tips.get(variant).add(part);
                }
            }
            if(dark&&handle.isEmpty())throw new IllegalStateException("Dark Harvest handle missing");
            for(int v=0;v<variants;v++){
                for(int i=0;i<segments;i++)if(byVariant.get(v).get(i).isEmpty())
                    throw new IllegalStateException(String.format(Locale.ROOT,"Missing segment v%d/%d",v,i));
                if(tips.get(v).isEmpty())throw new IllegalStateException("Missing tip "+v);
            }
            return new ModelData(List.copyOf(handle),freeze(byVariant),freezeTips(tips));
        }catch(Exception ex){
            throw new IllegalStateException("Failed to load Terraria whip model "+resource,ex);
        }
    }

    private static List<List<List<MeshPart>>> freeze(List<List<List<MeshPart>>> input){
        List<List<List<MeshPart>>> result=new ArrayList<>();
        for(List<List<MeshPart>> variant:input){
            List<List<MeshPart>> v=new ArrayList<>();
            for(List<MeshPart> segment:variant)v.add(List.copyOf(segment));
            result.add(List.copyOf(v));
        }
        return List.copyOf(result);
    }

    private static List<List<MeshPart>> freezeTips(List<List<MeshPart>> input){
        List<List<MeshPart>> result=new ArrayList<>();
        for(List<MeshPart> list:input)result.add(List.copyOf(list));
        return List.copyOf(result);
    }

    private static void mapOutliner(JsonElement node,GroupInfo inherited,Map<String,GroupInfo> groups,
                                    Map<String,GroupInfo> elementGroups){
        if(node.isJsonPrimitive()){
            if(inherited!=null)elementGroups.put(node.getAsString(),inherited);
            return;
        }
        if(!node.isJsonObject())return;
        JsonObject object=node.getAsJsonObject();
        GroupInfo current=inherited;
        if(object.has("uuid")){
            GroupInfo own=groups.get(object.get("uuid").getAsString());
            if(own!=null)current=own;
        }
        if(object.has("children"))for(JsonElement child:object.getAsJsonArray("children"))
            mapOutliner(child,current,groups,elementGroups);
    }

    private static MeshPart readCube(JsonObject element, float[] pivot, float width, float height) {
        List<Face> faces = new ArrayList<>(6);
        for (WhipBlockbenchCube.Quad quad : WhipBlockbenchCube.read(element, pivot, width, height)) {
            Vertex[] vertices = new Vertex[4];
            for (int i = 0; i < vertices.length; i++) {
                float[] point = quad.corners()[i];
                float[] uv = quad.uv();
                vertices[i] = new Vertex(point[0], point[1], point[2],
                        i == 0 || i == 3 ? uv[2] : uv[0], i < 2 ? uv[3] : uv[1]);
            }
            faces.add(new Face(vertices, quad.texture(), quad.nx(), quad.ny(), quad.nz()));
        }
        return new MeshPart(List.copyOf(faces));
    }

    private static MeshPart readMesh(JsonObject element,float[] pivot,float textureWidth,float textureHeight){
        float[] origin=element.has("origin")?vec(element.getAsJsonArray("origin")):new float[]{0,0,0};
        float[] rotation=element.has("rotation")?vec(element.getAsJsonArray("rotation")):new float[]{0,0,0};
        Map<String,float[]> vertices=new HashMap<>();
        for(Map.Entry<String,JsonElement> entry:element.getAsJsonObject("vertices").entrySet()){
            float[] p=vec(entry.getValue().getAsJsonArray());
            if(hasRotation(rotation))rotateLocal(p,rotation);
            p[0]=(p[0]+origin[0]-pivot[0])*MODEL_UNIT;
            p[1]=(p[1]+origin[1]-pivot[1])*MODEL_UNIT;
            p[2]=(p[2]+origin[2]-pivot[2])*MODEL_UNIT;
            vertices.put(entry.getKey(),p);
        }
        List<Face> faces=new ArrayList<>();
        for(Map.Entry<String,JsonElement> entry:element.getAsJsonObject("faces").entrySet()){
            JsonObject face=entry.getValue().getAsJsonObject();
            if(!face.has("vertices"))continue;
            JsonArray order=face.getAsJsonArray("vertices");
            if(order.size()<3)continue;
            JsonObject uv=face.has("uv")&&face.get("uv").isJsonObject()?face.getAsJsonObject("uv"):new JsonObject();
            int texture=textureIndex(face);
            if(order.size()<=4){
                faces.add(face(order,uv,vertices,texture,textureWidth,textureHeight));
            }else{
                for(int i=1;i<order.size()-1;i++){
                    JsonArray tri=new JsonArray();
                    tri.add(order.get(0));
                    tri.add(order.get(i));
                    tri.add(order.get(i+1));
                    faces.add(face(tri,uv,vertices,texture,textureWidth,textureHeight));
                }
            }
        }
        return new MeshPart(List.copyOf(faces));
    }

    private static Face face(JsonArray order,JsonObject uv,Map<String,float[]> vertices,int texture,
                             float textureWidth,float textureHeight){
        int count=Math.min(order.size(),4);
        Vertex[] out=new Vertex[4];
        for(int i=0;i<4;i++){
            int source=Math.min(i,count-1);
            String key=order.get(source).getAsString();
            float[] p=vertices.get(key);
            if(p==null)throw new IllegalStateException("Missing vertex "+key);
            float u=0,v=0;
            if(uv.has(key)){
                JsonArray pair=uv.getAsJsonArray(key);
                u=pair.get(0).getAsFloat()/textureWidth;
                v=pair.get(1).getAsFloat()/textureHeight;
            }
            out[i]=new Vertex(p[0],p[1],p[2],u,v);
        }
        Vector3f normal=normal(out[0],out[1],out[2]);
        return new Face(out,texture,normal.x,normal.y,normal.z);
    }

    private static Vector3f normal(Vertex a,Vertex b,Vertex c){
        Vector3f ab=new Vector3f(b.x-a.x,b.y-a.y,b.z-a.z);
        Vector3f ac=new Vector3f(c.x-a.x,c.y-a.y,c.z-a.z);
        Vector3f n=ab.cross(ac);
        if(n.lengthSquared()<1.0E-10F)return new Vector3f(0,1,0);
        return n.normalize();
    }

    private static void rotateLocal(float[] point,float[] rotation){
        Vector3f v=new Vector3f(point[0],point[1],point[2]);
        new Quaternionf().rotationXYZ((float)Math.toRadians(rotation[0]),(float)Math.toRadians(rotation[1]),
                (float)Math.toRadians(rotation[2])).transform(v);
        point[0]=v.x;point[1]=v.y;point[2]=v.z;
    }

    private static boolean hasRotation(float[] r){return Math.abs(r[0])+Math.abs(r[1])+Math.abs(r[2])>1.0E-5F;}
    private static float[] vec(JsonArray a){return new float[]{a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat()};}
    private static int textureIndex(JsonObject face){
        if(!face.has("texture")||face.get("texture").isJsonNull())return 0;
        try{return face.get("texture").getAsInt();}catch(RuntimeException ignored){return 0;}
    }

    private record GroupInfo(String name,float[] origin){}
    private record ModelData(List<MeshPart> handle,List<List<List<MeshPart>>> segments,List<List<MeshPart>> tips){}
    private record Vertex(float x,float y,float z,float u,float v){}
    private record Face(Vertex[] vertices,int texture,float nx,float ny,float nz){}

    /** Camera-relative geometry prepared once and emitted with two light values.
     * Normals are transformed once per face, positions once per vertex. Keeping
     * UVs, alpha and face order here also preserves first-person depth behavior
     * and the existing emissive texture mask exactly. */
    private static final class LashBuffer {
        private static final int STRIDE=9;
        private float[] vertices;
        private int size;
        private final Vector4f position=new Vector4f();
        private final Vector3f normal=new Vector3f();

        LashBuffer(int capacity){vertices=new float[capacity*STRIDE];}
        void clear(){size=0;}
        boolean isEmpty(){return size==0;}

        void append(MeshPart part,PoseStack.Pose pose,int alpha){
            for(Face face:part.faces){
                if(face.texture!=1)continue;
                if(size+4*STRIDE>vertices.length)
                    vertices=Arrays.copyOf(vertices,Math.max(size+4*STRIDE,vertices.length*2));
                normal.set(face.nx,face.ny,face.nz).mul(pose.normal());
                for(Vertex vertex:face.vertices){
                    position.set(vertex.x,vertex.y,vertex.z,1.0F).mul(pose.pose());
                    vertices[size++]=position.x;
                    vertices[size++]=position.y;
                    vertices[size++]=position.z;
                    vertices[size++]=vertex.u;
                    vertices[size++]=vertex.v;
                    vertices[size++]=normal.x;
                    vertices[size++]=normal.y;
                    vertices[size++]=normal.z;
                    vertices[size++]=alpha;
                }
            }
        }

        void render(VertexConsumer consumer,int light,int overlay){
            for(int i=0;i<size;i+=STRIDE){
                // The complete-vertex API lets BufferBuilder use its packed
                // NEW_ENTITY fast path; wrappers retain the standard fallback.
                consumer.vertex(vertices[i],vertices[i+1],vertices[i+2],
                        1.0F,1.0F,1.0F,vertices[i+8]/255.0F,vertices[i+3],vertices[i+4],
                        overlay,light,vertices[i+5],vertices[i+6],vertices[i+7]);
            }
        }
    }

    private record MeshPart(List<Face> faces){
        int vertexCount(int texture){
            int count=0;
            for(Face face:faces)if(face.texture==texture)count+=face.vertices.length;
            return count;
        }

        void render(int texture,PoseStack stack,VertexConsumer consumer,int light,int overlay){
            render(texture,stack,consumer,light,overlay,255);
        }

        void render(int texture,PoseStack stack,VertexConsumer consumer,int light,int overlay,int alpha){
            PoseStack.Pose pose=stack.last();
            Vector4f position=new Vector4f();
            Vector3f normal=new Vector3f();
            for(Face face:faces){
                if(face.texture!=texture)continue;
                normal.set(face.nx,face.ny,face.nz).mul(pose.normal());
                for(Vertex vertex:face.vertices){
                    position.set(vertex.x,vertex.y,vertex.z,1.0F).mul(pose.pose());
                    consumer.vertex(position.x,position.y,position.z,
                            1.0F,1.0F,1.0F,alpha/255.0F,vertex.u,vertex.v,
                            overlay,light,normal.x,normal.y,normal.z);
                }
            }
        }
    }
}
