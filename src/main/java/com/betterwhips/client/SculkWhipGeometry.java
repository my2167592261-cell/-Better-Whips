package com.betterwhips.client;

import com.betterwhips.sculk.SculkWhipSolver;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Baked from the supplied BBModel; no texture was redrawn. Animated strips are
 * sampled frame-by-frame rather than bound as static Minecraft entity textures. */
final class SculkWhipGeometry {
    static final double SOCKET=(42-16)/32.0;
    static final double MODEL_LENGTH=176;
    private static final int TEXTURES=13;
    private static final RenderType[] TYPES=new RenderType[TEXTURES];
    private static final Model MODEL=load();
    // Tendril textures (1/2) use a single authored sheet per surface in the baked
    // geometry. NoCull exposes both sides without submitting coincident reversed faces.
    static {for(int i=0;i<TEXTURES;i++)TYPES[i]=RenderType.entityCutoutNoCull(new ResourceLocation("better_whips","textures/item/sculk/"+i+".png"));}
    private SculkWhipGeometry(){}
    record P(double x,double y,double z,float u,float v){P lerp(P b,double t){return new P(x+(b.x-x)*t,y+(b.y-y)*t,z+(b.z-z)*t,(float)(u+(b.u-u)*t),(float)(v+(b.v-v)*t));}}
    record Face(int texture,Vec3 normal,List<P> points,double center,double minY,double maxY){}
    record Model(List<List<Face>>[] handle,List<Face>[] rope,int[] frames,int[] times){}
    @SuppressWarnings("unchecked") private static Model load(){
        try(var in=SculkWhipGeometry.class.getResourceAsStream("/assets/better_whips/models/sculk_whip_geometry.json")){
            if(in==null)throw new IllegalStateException("Missing sculk model");
            JsonObject root=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
            List<List<Face>>[] h=new List[2];List<Face>[] r=new List[2];
            for(int i=0;i<2;i++){h[i]=new ArrayList<>();for(JsonElement a:root.getAsJsonArray("handle").get(i).getAsJsonArray())h[i].add(read(a.getAsJsonArray()));r[i]=read(root.getAsJsonArray("rope").get(i).getAsJsonArray());}
            int[] frames=new int[TEXTURES],times=new int[TEXTURES];for(int i=0;i<TEXTURES;i++){frames[i]=root.getAsJsonArray("frames").get(i).getAsInt();times[i]=root.getAsJsonArray("times").get(i).getAsInt();}
            return new Model(h,r,frames,times);
        }catch(Exception ex){throw new IllegalStateException("Could not load authored sculk whip geometry",ex);}
    }
    private static List<Face> read(JsonArray a){List<Face> faces=new ArrayList<>();for(JsonElement e:a){JsonArray f=e.getAsJsonArray();List<P> ps=new ArrayList<>();double center=0,minY=Double.POSITIVE_INFINITY,maxY=Double.NEGATIVE_INFINITY;for(JsonElement v:f.get(4).getAsJsonArray()){JsonArray q=v.getAsJsonArray();P p=new P(q.get(0).getAsDouble(),q.get(1).getAsDouble(),q.get(2).getAsDouble(),q.get(3).getAsFloat(),q.get(4).getAsFloat());ps.add(p);center+=p.y;minY=Math.min(minY,p.y);maxY=Math.max(maxY,p.y);}faces.add(new Face(f.get(0).getAsInt(),new Vec3(f.get(1).getAsDouble(),f.get(2).getAsDouble(),f.get(3).getAsDouble()),List.copyOf(ps),center/ps.size(),minY,maxY));}return List.copyOf(faces);}
    record Out(Vec3 point,Vec3 normal,float u,float v){}
    private static void emit(List<Out> ps,VertexConsumer c,PoseStack pose,int light,int overlay,int tex,double time){
        if(ps.size()<3)return;
        int frames=MODEL.frames[tex],frame=Math.floorMod((long)Math.floor(time/MODEL.times[tex]),frames);
        // Every Minecraft entity primitive is a quad. Use a degenerate fourth vertex for triangles.
        if(ps.size()==4){for(Out p:ps)vertex(p,c,pose,light,overlay,frames,frame);return;}
        for(int i=1;i+1<ps.size();i++){vertex(ps.get(0),c,pose,light,overlay,frames,frame);vertex(ps.get(i),c,pose,light,overlay,frames,frame);vertex(ps.get(i+1),c,pose,light,overlay,frames,frame);vertex(ps.get(i+1),c,pose,light,overlay,frames,frame);}
    }
    private static void vertex(Out p,VertexConsumer c,PoseStack stack,int light,int overlay,int frames,int frame){
        var pose=stack.last();Vec3 n=p.normal.normalize();
        // Clamp frame-edge sampling inside the selected frame (nearest-filtered vanilla pixel textures).
        float v=(float)((frame+Math.max(.00001,Math.min(.99999,p.v)))/frames);
        c.vertex(pose.pose(),(float)p.point.x,(float)p.point.y,(float)p.point.z).color(255,255,255,255).uv(p.u,v).overlayCoords(overlay).uv2(light).normal(pose.normal(),(float)n.x,(float)n.y,(float)n.z).endVertex();
    }
    private static int light(int tex,int light){return tex==7||tex==11?LightTexture.FULL_BRIGHT:light;}
    static void handle(PoseStack pose,MultiBufferSource buffers,int packedLight,int overlay,boolean foil,double time,boolean active,double open){
        int state=active?1:0;double f=Math.max(0,Math.min(6,open*6));int a=(int)f,b=Math.min(6,a+1);double t=f-a;
        var start=MODEL.handle[state].get(a);var end=MODEL.handle[state].get(b);
        for(int tex=0;tex<TEXTURES;tex++){
            VertexConsumer c=null;
            for(int j=0;j<start.size();j++){Face x=start.get(j),y=end.get(j);if(x.texture!=tex)continue;
                if(c==null)c=ItemRenderer.getFoilBufferDirect(buffers,TYPES[tex],true,foil);
                List<Out> ps=new ArrayList<>(x.points.size());Vec3 n=x.normal.lerp(y.normal,t);
                for(int k=0;k<x.points.size();k++){P p=x.points.get(k).lerp(y.points.get(k),t);ps.add(new Out(new Vec3(p.x/32,(p.y-16)/32,p.z/32),n,p.u,p.v));}
                emit(ps,c,pose,light(tex,packedLight),overlay,tex,time);
            }
        }
    }
    private static List<P> clip(List<P> in,double min){List<P> out=new ArrayList<>();for(int i=0;i<in.size();i++){P a=in.get(i),b=in.get((i+1)%in.size());boolean ia=a.y>=min,ib=b.y>=min;if(ia)out.add(a);if(ia!=ib)out.add(a.lerp(b,(min-a.y)/(b.y-a.y)));}return out;}
    // Curved coordinates follow a parallel-transported local frame instead of rotating
    // each 24px visual module as a rigid body. No seam opens at a solver node.
    private static final class Curve {
        final Vec3[] p,tangent,right,depth;final int first;final double cut;
        record Section(Vec3 center,Vec3 right,Vec3 tangent,Vec3 depth){}
        final Map<Double,Section> sections=new HashMap<>();
        Curve(Vec3[] points,double length){p=points;cut=MODEL_LENGTH-length*16;first=Math.max(0,44-(int)Math.ceil(length/.25-1e-7));tangent=new Vec3[p.length];right=new Vec3[p.length];depth=new Vec3[p.length];
            Vec3 r=new Vec3(1,0,0);
            for(int i=first;i<p.length;i++){
                Vec3 a=p[Math.max(first,i-1)],b=p[Math.min(p.length-1,i+1)];Vec3 t=b.subtract(a).normalize();if(t.lengthSqr()<1e-8)t=i>first?tangent[i-1]:new Vec3(0,1,0);
                Vec3 q=r.subtract(t.scale(r.dot(t)));if(q.lengthSqr()<1e-8){Vec3 fallback=Math.abs(t.z)<.9?new Vec3(0,0,1):new Vec3(0,1,0);q=fallback.subtract(t.scale(t.dot(fallback)));}
                r=q.normalize();tangent[i]=t;right[i]=r;depth[i]=r.cross(t).normalize();
            }
        }
        private Section section(double y){
            int i=Math.max(first,Math.min(43,(int)Math.floor(y/4)));double lo=i==first?cut:i*4,hi=(i+1)*4;double f=hi<=lo?0:Math.max(0,Math.min(1,(y-lo)/(hi-lo)));
            Vec3 center=p[i].lerp(p[i+1],f),r=right[i].lerp(right[i+1],f).normalize(),t=tangent[i].lerp(tangent[i+1],f).normalize(),d=r.cross(t).normalize();
            return new Section(center,r,t,d);
        }
        Out map(P v,Vec3 normal){
            double y=Math.max(cut,Math.min(MODEL_LENGTH,v.y));Section s=sections.computeIfAbsent(y,this::section);
            Vec3 point=s.center.add(s.right.scale(v.x/32)).add(s.depth.scale(v.z/32));Vec3 n=s.right.scale(normal.x).add(s.tangent.scale(normal.y)).add(s.depth.scale(normal.z));
            return new Out(point,n,v.u,v.v);
        }
    }
    static void rope(PoseStack pose,MultiBufferSource buffers,int packedLight,int overlay,boolean foil,double time,double pulseAge,double length,Vec3[] points){
        if(length<=.0001)return;Curve curve=new Curve(points,length);double cut=curve.cut;
        var inactive=MODEL.rope[0];var active=MODEL.rope[1];
        @SuppressWarnings("unchecked") List<Face>[] lists=new List[TEXTURES];for(int k=0;k<TEXTURES;k++)lists[k]=new ArrayList<>();
        for(int i=0;i<inactive.size();i++){
            Face base=inactive.get(i);double distance=Math.max(0,(base.center-cut)/16.0);boolean lit=pulseAge>=distance&&pulseAge<distance+40;
            Face f=lit?active.get(i):base;
            if(f.maxY<cut)continue;lists[f.texture].add(f);
        }
        for(int tex=0;tex<TEXTURES;tex++){if(lists[tex].isEmpty())continue;VertexConsumer c=ItemRenderer.getFoilBufferDirect(buffers,TYPES[tex],true,foil);
            for(Face f:lists[tex]){var ps=f.minY>=cut?f.points:clip(f.points,cut);if(ps.size()<3)continue;if(ps.size()==4){int frames=MODEL.frames[tex],frame=Math.floorMod((long)Math.floor(time/MODEL.times[tex]),frames);for(P v:ps)vertex(curve.map(v,f.normal),c,pose,light(tex,packedLight),overlay,frames,frame);}
                else {List<Out> vertices=new ArrayList<>(ps.size());for(P v:ps)vertices.add(curve.map(v,f.normal));emit(vertices,c,pose,light(tex,packedLight),overlay,tex,time);}}
        }
    }
}
