package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipKind;
import com.betterwhips.castlevania.CastlevaniaWhipMotion;
import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class CastlevaniaWhipGeometry {
    private static final Map<CastlevaniaWhipKind, CastlevaniaWhipGeometry> MODELS =
            new EnumMap<>(CastlevaniaWhipKind.class);
    private record Bone(String name,Vector3f pivot) {}
    private record Vertex(Vector3f position,float u,float v) {}
    private record Face(Vertex[] vertices,Vector3f normal) {}
    private final List<List<Face>> parts=new ArrayList<>();
    private final List<List<CastlevaniaFlameMesh.Shell>> flames=new ArrayList<>();
    private final double[] fractions=new double[49];
    final RenderType type;
    private final CastlevaniaWhipKind kind;
    private final SoftWhipSeams.Chain seams;

    static CastlevaniaWhipGeometry get(CastlevaniaWhipKind kind) {
        return MODELS.computeIfAbsent(kind, CastlevaniaWhipGeometry::loadModel);
    }

    private static CastlevaniaWhipGeometry loadModel(CastlevaniaWhipKind kind) {
        String resource = "/assets/better_whips/models/entity/" + (kind == CastlevaniaWhipKind.LEATHER ? "" : "mc/") + kind.id + ".bbmodel";
        return new CastlevaniaWhipGeometry(kind, resource);
    }

    private CastlevaniaWhipGeometry(CastlevaniaWhipKind kind, String resource) {
        this.kind=kind;
        SoftWhipSeams.Builder[] builders=new SoftWhipSeams.Builder[48];
        for(int i=0;i<48;i++)builders[i]=new SoftWhipSeams.Builder();
        type=WhipModelAppearance.mcResource(resource)
                && (kind==CastlevaniaWhipKind.CHAIN||kind==CastlevaniaWhipKind.MORNING_STAR||kind==CastlevaniaWhipKind.FLAME)
                ? RenderType.entityCutout(WhipModelAppearance.mcTexture(WhipModelAppearance.weapon(kind)))
                : RenderType.entityCutoutNoCull(WhipModelAppearance.mcResource(resource) ? WhipModelAppearance.mcTexture(WhipModelAppearance.weapon(kind)) : new ResourceLocation("better_whips","textures/item/"+kind.id+".png"));
        for(int i=0;i<50;i++){parts.add(new ArrayList<>());flames.add(new ArrayList<>());}
        try(var in=CastlevaniaWhipGeometry.class.getResourceAsStream(resource)) {
            if(in==null)throw new IllegalStateException(kind.id);
            JsonObject model=JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject resolution=model.getAsJsonObject("resolution");
            float width=resolution.get("width").getAsFloat(),height=resolution.get("height").getAsFloat();
            Map<String,Bone> bones=new HashMap<>(),owners=new HashMap<>();
            for(JsonElement raw:model.getAsJsonArray("groups")) {
                JsonObject b=raw.getAsJsonObject();
                Bone bone=new Bone(b.get("name").getAsString(),vec(b.getAsJsonArray("origin")));
                bones.put(b.get("uuid").getAsString(),bone);
                int i=index(bone.name);
                if(i>=1)fractions[i-1]=-bone.pivot.z/(kind.length*16);
            }
            for(JsonElement n:model.getAsJsonArray("outliner"))map(n,null,bones,owners);
            for(JsonElement raw:model.getAsJsonArray("elements")) {
                JsonObject e=raw.getAsJsonObject();Bone bone=owners.get(e.get("uuid").getAsString());
                if(bone==null)continue;int i=index(bone.name);
                if(i<0)continue;
                int first=parts.get(i).size();
                if("mesh".equals(e.get("type").getAsString()))mesh(e,bone.pivot,parts.get(i));
                else if("cube".equals(e.get("type").getAsString())){
                    if(WhipModelAppearance.mcResource(resource))mcCube(e,bone.pivot,parts.get(i),width,height);
                    else cube(e,bone.pivot,parts.get(i));
                }
                String name=e.get("name").getAsString();
                if(kind==CastlevaniaWhipKind.FLAME&&i==49&&!flatCube(e)){
                    List<Vector3f[]> polygons=new ArrayList<>();
                    for(int j=first;j<parts.get(i).size();j++){
                        Face f=parts.get(i).get(j);Vector3f[] polygon=new Vector3f[f.vertices.length];
                        for(int k=0;k<polygon.length;k++)polygon[k]=f.vertices[k].position;
                        polygons.add(polygon);
                    }
                    if(!polygons.isEmpty())flames.get(i).add(new CastlevaniaFlameMesh.Shell(polygons,true));
                }
                if(i>=1&&i<=48&&kind.soft&&(kind==CastlevaniaWhipKind.LEATHER&&name.startsWith("leather_segment_")||kind==CastlevaniaWhipKind.THORN&&name.startsWith("living_stem"))){
                    for(int j=first;j<parts.get(i).size();j++){
                        Face f=parts.get(i).get(j);float[][] v=new float[f.vertices.length][5];
                        for(int k=0;k<v.length;k++){
                            Vertex a=f.vertices[k];v[k]=new float[]{a.position.x,a.position.y,a.position.z,a.u,a.v};
                        }
                        builders[i-1].face(v,f.normal.x,f.normal.y,f.normal.z);
                    }
                }
            }
            if(kind==CastlevaniaWhipKind.FLAME)loadFlameShells();
            for(int i=0;i<49;i++)if(parts.get(i).isEmpty())throw new IllegalStateException(kind.id+" part "+i);
        }catch(Exception ex){throw new IllegalStateException(kind.id,ex);}
        if(kind.soft){
            SoftWhipSeams.Profile[] profiles=new SoftWhipSeams.Profile[48];
            for(int i=0;i<48;i++)profiles[i]=builders[i].build((fractions[i+1]-fractions[i])*kind.length);
            seams=new SoftWhipSeams.Chain(profiles);
        }else seams=null;
    }

    // The flame animation uses a curved shell.
    // Load only effect geometry; no handle, texture, or obsolete render model is retained.
    private void loadFlameShells() throws java.io.IOException {
        try(var in=CastlevaniaWhipGeometry.class.getResourceAsStream("/assets/better_whips/models/effects/castlevania_flame_shells.json")) {
            if(in==null)throw new IllegalStateException("Missing flame shell geometry");
            for(JsonElement raw:JsonParser.parseReader(new InputStreamReader(in,StandardCharsets.UTF_8)).getAsJsonArray()) {
                JsonObject shell=raw.getAsJsonObject(), e=shell.getAsJsonObject("element");
                int i=shell.get("segment").getAsInt();
                if(i<1||i>48)throw new IllegalStateException("Invalid flame shell segment "+i);
                Vector3f pivot=vec(shell.getAsJsonArray("pivot"));
                List<Face> faces=new ArrayList<>();
                if("mesh".equals(e.get("type").getAsString()))mesh(e,pivot,faces);
                else if("cube".equals(e.get("type").getAsString()))cube(e,pivot,faces);
                List<Vector3f[]> polygons=new ArrayList<>();
                for(Face f:faces){
                    Vector3f[] polygon=new Vector3f[f.vertices.length];
                    for(int k=0;k<polygon.length;k++)polygon[k]=f.vertices[k].position;
                    polygons.add(polygon);
                }
                String name=e.get("name").getAsString();
                if(!polygons.isEmpty())flames.get(i).add(new CastlevaniaFlameMesh.Shell(polygons,name.contains("beveled_ring")||name.equals("molten_solar_core")));
            }
            for(int i=1;i<=48;i++)if(flames.get(i).isEmpty())throw new IllegalStateException("Missing flame shell segment "+i);
        }
    }

    private static int index(String name) {
        if(name.equals("handle"))return 0;
        if(name.equals("whip_tip"))return 49;
        if(name.startsWith("whip_segment_"))return Integer.parseInt(name.substring(13));
        return -1;
    }

    private static void map(JsonElement node,Bone parent,Map<String,Bone> bones,Map<String,Bone> owners) {
        if(node.isJsonPrimitive()){if(parent!=null)owners.put(node.getAsString(),parent);return;}
        JsonObject o=node.getAsJsonObject();
        Bone bone=o.has("uuid")?bones.getOrDefault(o.get("uuid").getAsString(),parent):parent;
        if(o.has("children"))for(JsonElement child:o.getAsJsonArray("children"))map(child,bone,bones,owners);
    }

    private static Vector3f vec(JsonArray a){return new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat());}
    private static Vector3f vec(JsonObject o,String key){return o.has(key)?vec(o.getAsJsonArray(key)):new Vector3f();}
    private static Quaternionf rotation(JsonObject e){Vector3f r=vec(e,"rotation").mul((float)Math.PI/180);return new Quaternionf().rotationXYZ(r.x,r.y,r.z);}
    private static Vertex vertex(Vector3f p,float u,float v){return new Vertex(p,u/256,v/256);}
    private static void face(List<Face> out,Vertex[] v){
        Vector3f a=new Vector3f(v[1].position).sub(v[0].position),b=new Vector3f(v[2].position).sub(v[0].position);
        Vector3f normal=a.cross(b);if(normal.lengthSquared()<1e-12)return;
        out.add(new Face(v,normal.normalize()));
    }
    private static void mesh(JsonObject e,Vector3f pivot,List<Face> out){
        Vector3f origin=vec(e,"origin");Quaternionf q=rotation(e);Map<String,Vector3f> vertices=new HashMap<>();
        e.getAsJsonObject("vertices").entrySet().forEach(x->vertices.put(x.getKey(),vec(x.getValue().getAsJsonArray()).rotate(q).add(origin).sub(pivot).div(16)));
        for(var entry:e.getAsJsonObject("faces").entrySet()){
            JsonObject f=entry.getValue().getAsJsonObject();if(!f.has("vertices")||!f.has("uv"))continue;
            JsonArray order=f.getAsJsonArray("vertices");JsonObject uv=f.getAsJsonObject("uv");
            if(order.size()<3)continue;
            Vertex[] v=new Vertex[order.size()];
            for(int i=0;i<v.length;i++){String id=order.get(i).getAsString();JsonArray u=uv.getAsJsonArray(id);v[i]=vertex(vertices.get(id),u.get(0).getAsFloat(),u.get(1).getAsFloat());}
            if(v.length==4)face(out,v);else for(int i=1;i<v.length-1;i++)face(out,new Vertex[]{v[0],v[i],v[i+1],v[i+1]});
        }
    }
    private static boolean flatCube(JsonObject e){
        if(!"cube".equals(e.get("type").getAsString()))return false;
        Vector3f size=vec(e,"to").sub(vec(e,"from"));
        return Math.abs(size.x)<1e-6||Math.abs(size.y)<1e-6||Math.abs(size.z)<1e-6;
    }
    private static void mcCube(JsonObject e,Vector3f pivot,List<Face> out,float width,float height){
        for(WhipBlockbenchCube.McQuad quad:WhipBlockbenchCube.readMc(e,new float[]{pivot.x,pivot.y,pivot.z},width,height)){
            Vertex[] v=new Vertex[4];
            for(int i=0;i<4;i++){
                float[] p=quad.corners()[i],uv=quad.uv()[i];
                v[i]=new Vertex(new Vector3f(p[0],p[1],p[2]),uv[0],uv[1]);
            }
            out.add(new Face(v,new Vector3f(quad.nx(),quad.ny(),quad.nz())));
        }
    }
    private static void cube(JsonObject e,Vector3f pivot,List<Face> out){
        Vector3f a=vec(e,"from"),b=vec(e,"to"),origin=vec(e,"origin");Quaternionf q=rotation(e);
        float x=a.x,y=a.y,z=a.z,X=b.x,Y=b.y,Z=b.z;
        for(var entry:e.getAsJsonObject("faces").entrySet()){
            JsonObject f=entry.getValue().getAsJsonObject();if(!f.has("uv")||(f.has("texture")&&f.get("texture").isJsonNull()))continue;
            float[][] points=switch(entry.getKey()){
                case "north"->new float[][]{{X,y,z},{x,y,z},{x,Y,z},{X,Y,z}};
                case "south"->new float[][]{{x,y,Z},{X,y,Z},{X,Y,Z},{x,Y,Z}};
                case "west"->new float[][]{{x,y,z},{x,y,Z},{x,Y,Z},{x,Y,z}};
                case "east"->new float[][]{{X,y,Z},{X,y,z},{X,Y,z},{X,Y,Z}};
                case "up"->new float[][]{{x,Y,Z},{X,Y,Z},{X,Y,z},{x,Y,z}};
                case "down"->new float[][]{{x,y,z},{X,y,z},{X,y,Z},{x,y,Z}};
                default->null;
            };if(points==null)continue;
            JsonArray uv=f.getAsJsonArray("uv");float u0=uv.get(0).getAsFloat(),v0=uv.get(1).getAsFloat(),u1=uv.get(2).getAsFloat(),v1=uv.get(3).getAsFloat();
            float[][] corners={{u1,v1},{u0,v1},{u0,v0},{u1,v0}};
            int turn=f.has("rotation")?Math.floorMod(f.get("rotation").getAsInt()/90,4):0;
            Vertex[] v=new Vertex[4];
            for(int i=0;i<4;i++){
                float[] p=points[i],u=corners[(i+turn)%4];
                v[i]=vertex(new Vector3f(p[0],p[1],p[2]).sub(origin).rotate(q).add(origin).sub(pivot).div(16),u[0],u[1]);
            }face(out,v);
        }
    }

    void renderHandle(PoseStack stack,VertexConsumer out,int light,int overlay){
        stack.pushPose();
        if(kind==CastlevaniaWhipKind.THORN)stack.mulPose(Axis.YP.rotationDegrees(90));
        render(0,stack,out,light,overlay);stack.popPose();
    }
    private void render(int index,PoseStack stack,VertexConsumer out,int light,int overlay){
        if(kind==CastlevaniaWhipKind.FLAME||kind==CastlevaniaWhipKind.MORNING_STAR)light=LightTexture.FULL_BRIGHT;
        var pose=stack.last();
        for(Face face:parts.get(index))for(Vertex v:face.vertices){
            Vector3f p=v.position,n=face.normal;
            out.vertex(pose.pose(),p.x,p.y,p.z).color(255,255,255,255).uv(v.u,v.v).overlayCoords(overlay).uv2(light).normal(pose.normal(),n.x,n.y,n.z).endVertex();
        }
    }
    private static Vec3 along(Vec3[] points,double[] arc,double fraction){
        double d=arc[arc.length-1]*Math.max(0,Math.min(1,fraction));int j=1;
        while(j<arc.length-1&&arc[j]<d)j++;
        return points[j-1].lerp(points[j],(d-arc[j-1])/Math.max(1e-9,arc[j]-arc[j-1]));
    }
    void renderWorldLash(Vec3[] points,Vec3 right,PoseStack stack,MultiBufferSource source,Vec3 camera,int light,int overlay,Level level){
        renderLash(points,right,stack,source.getBuffer(type),camera,light,overlay,level,null,null,null,null);
    }
    void renderHandLash(Vec3[] local,Vec3[] world,Vec3 right,PoseStack stack,VertexConsumer out,int light,int overlay,net.minecraft.world.entity.player.Player player,Vec3 camera){
        renderLash(local,right,stack,out,Vec3.ZERO,light,overlay,player.level(),world,player,camera,null);
    }
    void renderLash(Vec3[] points,Vec3 right,PoseStack stack,VertexConsumer out,Vec3 camera,int light,int overlay){
        renderLash(points,right,stack,out,camera,light,overlay,null,null,null,null,null);
    }
    void renderFlameLash(Vec3[] points,Vec3[] world,Vec3 right,PoseStack stack,MultiBufferSource buffers,Vec3 camera,net.minecraft.world.entity.player.Player owner,CastlevaniaWhipMotion.State motion,float partial,Vec3 bx,Vec3 by,Vec3 bz,boolean firstPerson){
        if(kind!=CastlevaniaWhipKind.FLAME)return;
        var frame=new CastlevaniaFlameMesh.Frame(motion,owner,camera,partial,bx,by,bz,firstPerson);
        if(frame.detail==0)return;
        renderLash(points,right,stack,buffers.getBuffer(frame.type()),firstPerson?Vec3.ZERO:camera,0,0,owner.level(),world,firstPerson?owner:null,firstPerson?camera:null,frame);
    }
    private static Quaternionf oriented(float x,float y,float z,Vec3 axis,Vec3 right){
        Quaternionf q=new Quaternionf().rotationTo(x,y,z,(float)axis.x,(float)axis.y,(float)axis.z);
        Vec3 projected=right.subtract(axis.scale(right.dot(axis))).normalize();
        if(projected.lengthSqr()>1e-9){
            Vector3f current=new Vector3f(1,0,0).rotate(q);Vec3 v=new Vec3(current.x,current.y,current.z);
            double roll=Math.atan2(axis.dot(v.cross(projected)),v.dot(projected));
            q=new Quaternionf().fromAxisAngleRad((float)axis.x,(float)axis.y,(float)axis.z,(float)roll).mul(q);
        }
        return q;
    }
    private void renderLash(Vec3[] points,Vec3 right,PoseStack stack,VertexConsumer out,Vec3 camera,int light,int overlay,Level level,Vec3[] world,net.minecraft.world.entity.player.Player player,Vec3 view,CastlevaniaFlameMesh.Frame flame){
        double[] arc=new double[points.length];for(int i=1;i<points.length;i++)arc[i]=arc[i-1]+points[i].distanceTo(points[i-1]);
        Vec3[] nodes=new Vec3[49];for(int i=0;i<nodes.length;i++)nodes[i]=along(points,arc,fractions[i]);
        Vec3[] lighting=nodes;
        if(world!=null){
            double[] worldArc=new double[world.length];for(int i=1;i<world.length;i++)worldArc[i]=worldArc[i-1]+world[i].distanceTo(world[i-1]);
            lighting=new Vec3[49];for(int i=0;i<lighting.length;i++)lighting[i]=along(world,worldArc,fractions[i]);
        }
        SoftWhipSeams.Cursor seam=seams==null?null:seams.cursor();
        for(int i=0;i<49;i++){
            Vec3 p=nodes[i],axis=(i==48?p.subtract(nodes[i-1]):nodes[i+1].subtract(p)).normalize();
            if(axis.lengthSqr()<1e-10)continue;
            Quaternionf q=oriented(0,0,-1,axis,right);
            Vec3 start=lighting[i],end=i==48?start:lighting[i+1];
            if(player!=null&&!WhipShaderpackOcclusion.visible(level,view,start,end,player))continue;
            int segmentLight=flame!=null||level==null?light:LevelRenderer.getLightColor(level,BlockPos.containing(start.lerp(end,.5)));
            stack.pushPose();stack.translate(p.x-camera.x,p.y-camera.y,p.z-camera.z);stack.mulPose(q);
            if(kind==CastlevaniaWhipKind.THORN)stack.mulPose(Axis.ZN.rotationDegrees(90));
            float stretch=1;
            if(i<48){
                double rest=(fractions[i+1]-fractions[i])*kind.length;
                if(rest>1e-8){stretch=(float)Math.max(.25,Math.min(2,nodes[i+1].distanceTo(p)/rest));stack.scale(1,1,stretch);}
            }
            if(flame!=null)flame.draw(flames.get(i+1),i,fractions[i],start,q,stretch,stack,out);
            else{
                render(i+1,stack,out,segmentLight,overlay);
                if(seam!=null&&i<48)seam.draw(i,stack,out,segmentLight,overlay,255,255,255,255);
            }
            stack.popPose();
        }
    }
}
