package com.betterwhips.client;

import com.betterwhips.castlevania.CastlevaniaWhipMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

final class CastlevaniaFlameMesh {
    static final RenderType FALLBACK=WhipTrailRenderType.createSoftTrail("castlevania_attached_flame");
    private static final Vec3 UP=new Vec3(0,1,0);
    private CastlevaniaFlameMesh(){}

    private record Key(int x,int y,int z){
        Key(Vector3f p){this(Math.round(p.x*1000000),Math.round(p.y*1000000),Math.round(p.z*1000000));}
    }
    static final class Shell {
        private final Vector3f[] points,normals;
        private final int[] faces;
        private final double[] phases;
        private final float[] xyz;
        private final int[] opacity;
        final boolean primary;
        private final float[] samples=new float[WorldFlamePixels.MAX_SAMPLES*6];
        private final Vector3f scratch=new Vector3f();
        Shell(List<Vector3f[]> polygons,boolean primary){
            this.primary=primary;
            Map<Key,Integer> indices=new HashMap<>();
            List<Vector3f> vertices=new ArrayList<>(),sums=new ArrayList<>();
            List<Integer> topology=new ArrayList<>();double volume=0;
            for(Vector3f[] polygon:polygons){
                if(polygon.length!=4)continue;
                Vector3f a=polygon[0],b=polygon[1],c=polygon[2],d=polygon[3];
                Vector3f normal=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).add(new Vector3f(c).sub(a).cross(new Vector3f(d).sub(a)));
                if(normal.lengthSquared()<1e-16)continue;
                volume+=a.dot(new Vector3f(b).cross(c))+a.dot(new Vector3f(c).cross(d));
                int previous=-1;
                for(Vector3f p:polygon){
                    int j=indices.computeIfAbsent(new Key(p),key->{vertices.add(new Vector3f(p));sums.add(new Vector3f());return vertices.size()-1;});
                    topology.add(j);if(j!=previous)sums.get(j).add(normal);previous=j;
                }
            }
            points=vertices.toArray(Vector3f[]::new);normals=sums.toArray(Vector3f[]::new);
            faces=topology.stream().mapToInt(Integer::intValue).toArray();phases=new double[points.length];xyz=new float[points.length*6];opacity=new int[points.length*2];
            for(int i=0;i<points.length;i++){
                Vector3f p=points[i],n=normals[i];if(n.lengthSquared()>1e-20)n.normalize().mul(volume<0?-1:1);else n.set(0,1,0);
                phases[i]=p.x*109.7+p.y*79.1+p.z*127.3;
            }
        }
        void draw(PoseStack stack,VertexConsumer out,Vector3f up,Vector3f wind,Vector3f view,double clock,double seed,int detail,WorldGrid grid){
            Matrix4f matrix=stack.last().pose();
            for(int i=0;i<points.length;i++){
                Vector3f p=points[i],n=normals[i];double phase=phases[i]+seed;
                double noise=.5+.5*Math.sin(clock*15+phase+1.15*Math.sin(clock*7-phase*.7));
                double peak=noise*noise*noise;
                double facing=Math.max(0,n.dot(up));
                double offset=.0045+.0055*noise;
                double lift=.009+.047*peak*(.48+.52*facing);
                double edge=1-Math.min(1,Math.abs(n.dot(view)));
                double visibility=.25+.65*edge+.10*peak;
                for(int layer=0;layer<2;layer++){
                    if(detail==1&&layer==1)break;
                    float s=layer==0?1f:.52f;
                    int j=(i*2+layer)*3;
                    opacity[i*2+layer]=(int)((layer==0?168:230)*visibility);
                    xyz[j]=p.x+s*(float)(n.x*offset+up.x*lift+wind.x*(.35+.65*noise));
                    xyz[j+1]=p.y+s*(float)(n.y*offset+up.y*lift+wind.y*(.35+.65*noise));
                    xyz[j+2]=p.z+s*(float)(n.z*offset+up.z*lift+wind.z*(.35+.65*noise));
                }
            }
            if(grid!=null){
                for(int i=0;i<xyz.length;i+=3){
                    grid.toGrid(xyz[i],xyz[i+1],xyz[i+2],scratch);
                    xyz[i]=scratch.x;xyz[i+1]=scratch.y;xyz[i+2]=scratch.z;
                }
            }
            for(int layer=0;layer<(detail==1?1:2);layer++){
                int color=layer==0?(detail==1?0xFA5918:0xE72A15):0xFF851B;
                if(grid==null){
                    for(int index:faces){int j=(index*2+layer)*3;out.vertex(matrix,xyz[j],xyz[j+1],xyz[j+2]).color(color>>16&255,color>>8&255,color&255,opacity[index*2+layer]).endVertex();}
                }else for(int k=0;k<faces.length;k+=4){
                    int a=(faces[k]*2+layer)*3,b=(faces[k+1]*2+layer)*3,c=(faces[k+2]*2+layer)*3,d=(faces[k+3]*2+layer)*3;
                    emitPixels(matrix,out,grid,a,b,c,color);
                    if(a!=c&&c!=d&&d!=a)emitPixels(matrix,out,grid,a,c,d,color);
                }
            }
        }
        private void emitPixels(Matrix4f matrix,VertexConsumer out,WorldGrid grid,int a,int b,int c,int color){
            int axis=FlameSpatialPatch.triangleAxis(xyz,a,b,c);
            int n=WorldFlamePixels.sample(xyz,a,b,c,axis,opacity[a/3],opacity[b/3],opacity[c/3],samples);
            int u=(axis+1)%3,v=(axis+2)%3;
            for(int j=0;j<n;j++){
                int i=j*6,alpha=Math.round(samples[i+4]);if(alpha<1)continue;
                float half=samples[i+3]*.5f;
                for(int k=0;k<4;k++){
                    float du=k==0||k==3?-half:half,dv=k<2?-half:half;
                    float x=samples[i]+(u==0?du:v==0?dv:0),y=samples[i+1]+(u==1?du:v==1?dv:0),z=samples[i+2]+(u==2?du:v==2?dv:0);
                    grid.toLocal(x,y,z,scratch);
                    out.vertex(matrix,scratch.x,scratch.y,scratch.z).color(color>>16&255,color>>8&255,color&255,alpha).endVertex();
                }
            }
        }
    }
    // Convert after animation and segment stretching, not before. In first
    // person the captured world basis also cancels hand/camera rotations.
    private static final class WorldGrid {
        final Matrix3f localToWorld,worldToLocal;
        final float x,y,z;
        WorldGrid(Vector3f bx,Vector3f by,Vector3f bz,Vec3 origin){
            worldToLocal=new Matrix3f(bx.x,bx.y,bx.z,by.x,by.y,by.z,bz.x,bz.y,bz.z);
            localToWorld=new Matrix3f(worldToLocal).invert();
            x=phase(origin.x);y=phase(origin.y);z=phase(origin.z);
        }
        private static float phase(double p){return (float)(p-Math.floor(p/WorldFlamePixels.BASE)*WorldFlamePixels.BASE);}
        void toGrid(float a,float b,float c,Vector3f dest){localToWorld.transform(dest.set(a,b,c));dest.add(x,y,z);}
        void toLocal(float a,float b,float c,Vector3f dest){worldToLocal.transform(dest.set(a-x,b-y,c-z));}
    }
    static final class Frame {
        final int detail;
        private final boolean spatial;
        RenderType type(){return FALLBACK;}
        private final double clock,seed,invDt;
        private final Vec3[] before,after;
        private final Vec3 bx,by,bz,camera;
        Frame(CastlevaniaWhipMotion.State motion,Player owner,Vec3 camera,float partial,Vec3 bx,Vec3 by,Vec3 bz,boolean firstPerson){
            this.bx=bx;this.by=by;this.bz=bz;this.camera=camera;
            double distance=owner.distanceToSqr(camera);
            detail=firstPerson||distance<144?2:distance<2304?1:0;
            spatial=detail==2&&!ShaderCompat.isShaderPackInUse();
            clock=(owner.level().getGameTime()+partial)*.05;seed=owner.getId()*.618;
            var frames=motion.frames();
            if(motion.continuousFrames()&&frames!=null&&frames.length>1){
                int n=frames.length-1,j=Math.min(n,Math.max(0,(int)Math.round(partial*n)));
                int lo=Math.max(0,j-2),hi=Math.min(n,j+2);
                before=frames[lo].points();after=frames[hi].points();invDt=20.0*n/(hi-lo);
            }else{before=null;after=null;invDt=0;}
        }
        private static Vec3 sample(Vec3[] points,double fraction){double u=Math.max(0,Math.min(1,fraction))*(points.length-1);int j=Math.min(points.length-2,(int)u);return points[j].lerp(points[j+1],u-j);}
        private Vec3 map(Vec3 v){return bx==null?v:bx.scale(v.x).add(by.scale(v.y)).add(bz.scale(v.z));}
        private Vector3f local(Vec3 v,Quaternionf inverse,float scale){Vec3 p=map(v);Vector3f result=new Vector3f((float)p.x,(float)p.y,(float)p.z).rotate(inverse);result.z/=scale;return result;}
        void draw(List<Shell> shells,int part,double fraction,Vec3 position,Quaternionf q,float stretch,PoseStack stack,VertexConsumer out){
            if(detail==0||shells.isEmpty())return;
            Vec3 velocity=before==null?Vec3.ZERO:sample(after,fraction).subtract(sample(before,fraction)).scale(invDt);
            double speed=velocity.length();if(!Double.isFinite(speed))return;
            Vec3 wind=speed<.001?Vec3.ZERO:velocity.scale(-Math.min(.075,speed*.0015)/speed);
            Quaternionf inverse=new Quaternionf(q).conjugate();
            Vector3f up=local(UP,inverse,stretch);if(up.lengthSquared()<1e-12)up.set(0,1,0);else up.normalize();
            up.mul((float)(1/(1+speed*.005)));
            Vector3f view=local(camera.subtract(position),inverse,stretch);
            if(view.lengthSquared()<1e-12)view.set(0,1,0);else view.normalize();
            Vector3f drag=local(wind,inverse,stretch);
            if(drag.lengthSquared()>.009)drag.normalize(.095f);
            WorldGrid grid=null;
            if(spatial){
                Vector3f x=local(new Vec3(1,0,0),inverse,stretch),y=local(UP,inverse,stretch),z=local(new Vec3(0,0,1),inverse,stretch);
                float det=x.dot(new Vector3f(y).cross(z));
                if(Float.isFinite(det)&&Math.abs(det)>1e-6f)grid=new WorldGrid(x,y,z,position);
            }
            int i=0;for(Shell shell:shells){if(detail==2||shell.primary)shell.draw(stack,out,up,drag,view,clock,seed+part*2.399963+i*.719,detail,grid);i++;}
        }
    }
}
