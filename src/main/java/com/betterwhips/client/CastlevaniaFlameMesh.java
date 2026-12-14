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
    private static final int SAMPLE_BATCH=32;
    private static final class SampleBatch {
        final float[][] samples=new float[SAMPLE_BATCH][WorldFlamePixels.MAX_SAMPLES*6];
        final int[] axes=new int[SAMPLE_BATCH],counts=new int[SAMPLE_BATCH];
        boolean busy;
    }
    private static final ThreadLocal<SampleBatch> SAMPLE_SCRATCH=ThreadLocal.withInitial(SampleBatch::new);

    private record Key(int x,int y,int z){
        Key(Vector3f p){this(Math.round(p.x*1000000),Math.round(p.y*1000000),Math.round(p.z*1000000));}
    }
    static final class Shell {
        private final Vector3f[] points,normals;
        private final int[] faces,triangles;
        private final double[] phases;
        private final float[] xyz;
        private final int[] opacity;
        final boolean primary;
        private final Vector3f scratch=new Vector3f();
        private static final int CACHE_LIMIT=4096;
        private static final class DrawKey {
            final Vector3f up=new Vector3f(),wind=new Vector3f(),view=new Vector3f();
            final Matrix3f basis=new Matrix3f();
            double clock,seed;int detail;boolean spatial;float x,y,z;
            void set(Vector3f u,Vector3f w,Vector3f v,double c,double s,int d,WorldGrid g){
                up.set(u);wind.set(w);view.set(v);clock=c;seed=s;detail=d;spatial=g!=null;
                if(spatial){basis.set(g.worldToLocal);x=g.x;y=g.y;z=g.z;}
            }
            boolean matches(Vector3f u,Vector3f w,Vector3f v,double c,double s,int d,WorldGrid g){
                return up.equals(u)&&wind.equals(w)&&view.equals(v)&&Double.compare(clock,c)==0&&Double.compare(seed,s)==0&&detail==d&&spatial==(g!=null)
                        &&(!spatial||(basis.equals(g.worldToLocal)&&Float.compare(x,g.x)==0&&Float.compare(y,g.y)==0&&Float.compare(z,g.z)==0));
            }
        }
        private long cachedFrame=Long.MIN_VALUE,lastRepeatedFrame=Long.MIN_VALUE;
        private boolean cachedValid;
        private final DrawKey cachedKey=new DrawKey();
        private boolean hasKey;
        private float[] cachedPositions;
        private int[] cachedColors;
        private int cachedCount;
        private boolean recording;
        private int emitted;
        private void vertex(Matrix4f matrix,FlameVertexBatch out,float x,float y,float z,int color,int alpha){
            out.vertex(matrix,x,y,z,color,alpha);
            emitted++;
            if(!recording)return;
            if(cachedCount==CACHE_LIMIT){recording=false;hasKey=false;return;}
            if(cachedColors==null){cachedColors=new int[64];cachedPositions=new float[192];}
            if(cachedCount==cachedColors.length){int cap=Math.min(CACHE_LIMIT,cachedColors.length*2);cachedColors=Arrays.copyOf(cachedColors,cap);cachedPositions=Arrays.copyOf(cachedPositions,cap*3);}
            int i=cachedCount*3;cachedPositions[i]=x;cachedPositions[i+1]=y;cachedPositions[i+2]=z;
            cachedColors[cachedCount++]=(alpha<<24)|color;
        }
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
            faces=topology.stream().mapToInt(Integer::intValue).toArray();
            int[] tri=new int[faces.length/4*6];int ntri=0;
            for(int k=0;k<faces.length;k+=4){
                int a=faces[k],b=faces[k+1],c=faces[k+2],d=faces[k+3];
                tri[ntri++]=a;tri[ntri++]=b;tri[ntri++]=c;
                if(a!=c&&c!=d&&d!=a){tri[ntri++]=a;tri[ntri++]=c;tri[ntri++]=d;}
            }
            triangles=Arrays.copyOf(tri,ntri);phases=new double[points.length];xyz=new float[points.length*6];opacity=new int[points.length*2];
            for(int i=0;i<points.length;i++){
                Vector3f p=points[i],n=normals[i];if(n.lengthSquared()>1e-20)n.normalize().mul(volume<0?-1:1);else n.set(0,1,0);
                phases[i]=p.x*109.7+p.y*79.1+p.z*127.3;
            }
        }
        void draw(PoseStack stack,FlameVertexBatch out,SampleBatch batch,Vector3f up,Vector3f wind,Vector3f view,double clock,double seed,int detail,WorldGrid grid){
            Matrix4f matrix=stack.last().pose();
            long started=WhipRenderDiagnostics.start();
            long frame=WhipRenderDiagnostics.frameId();
            boolean track=WhipRenderDiagnostics.inFrame();
            boolean repeated=track&&hasKey&&frame==cachedFrame&&cachedKey.matches(up,wind,view,clock,seed,detail,grid);
            if(repeated)lastRepeatedFrame=frame;
            if(repeated&&cachedValid){
                WhipRenderDiagnostics.cache(true);
                try{for(int i=0;i<cachedCount;i++){int j=i*3,color=cachedColors[i];out.vertex(matrix,cachedPositions[j],cachedPositions[j+1],cachedPositions[j+2],color&0xFFFFFF,color>>>24);}}
                finally{WhipRenderDiagnostics.vertices(cachedCount);WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.FLAME_SHELL,started);}return;
            }
            WhipRenderDiagnostics.cache(false);

            cachedFrame=frame;hasKey=track;if(track)cachedKey.set(up,wind,view,clock,seed,detail,grid);cachedCount=0;cachedValid=false;
            recording=track&&(repeated||lastRepeatedFrame==frame-1);emitted=0;
            boolean complete=false;
            try{
            for(int i=0;i<points.length;i++){
                Vector3f p=points[i],n=normals[i];double phase=phases[i]+seed;
                double noise=.5+.5*Math.sin(clock*15+phase+1.15*Math.sin(clock*7-phase*.7));
                double peak=noise*noise*noise;
                double facing=Math.max(0,n.dot(up));
                double offset=.0045+.0055*noise;
                double lift=.009+.047*peak*(.48+.52*facing);
                double edge=1-Math.min(1,Math.abs(n.dot(view)));
                double visibility=.25+.65*edge+.10*peak;
                double windScale=.35+.65*noise;
                float dx=(float)(n.x*offset+up.x*lift+wind.x*windScale);
                float dy=(float)(n.y*offset+up.y*lift+wind.y*windScale);
                float dz=(float)(n.z*offset+up.z*lift+wind.z*windScale);
                for(int layer=0;layer<(detail==1?1:2);layer++){
                    float s=layer==0?1f:.52f;
                    int j=(i*2+layer)*3;
                    opacity[i*2+layer]=(int)((layer==0?168:230)*visibility);
                    xyz[j]=p.x+s*dx;
                    xyz[j+1]=p.y+s*dy;
                    xyz[j+2]=p.z+s*dz;
                }
            }
            if(grid!=null){
                for(int i=0;i<xyz.length;i+=3){
                    if(detail==1&&(i/3&1)==1)continue;
                    grid.toGrid(xyz[i],xyz[i+1],xyz[i+2],scratch);
                    xyz[i]=scratch.x;xyz[i+1]=scratch.y;xyz[i+2]=scratch.z;
                }
            }
            for(int layer=0;layer<(detail==1?1:2);layer++){
                int color=layer==0?(detail==1?0xFA5918:0xE72A15):0xFF851B;
                if(grid==null){
                    for(int index:faces){int j=(index*2+layer)*3;vertex(matrix,out,xyz[j],xyz[j+1],xyz[j+2],color,opacity[index*2+layer]);}
                }else for(int k=0;k<triangles.length;){
                    int count=Math.min(SAMPLE_BATCH,(triangles.length-k)/3);
                    long sampled=WhipRenderDiagnostics.start();
                    for(int t=0;t<count;t++,k+=3){
                        int a=(triangles[k]*2+layer)*3,b=(triangles[k+1]*2+layer)*3,c=(triangles[k+2]*2+layer)*3;
                        int axis=FlameSpatialPatch.triangleAxis(xyz,a,b,c);batch.axes[t]=axis;
                        batch.counts[t]=WorldFlamePixels.sample(xyz,a,b,c,axis,opacity[a/3],opacity[b/3],opacity[c/3],batch.samples[t]);
                    }
                    WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.FLAME_SAMPLE,sampled,count);
                    for(int t=0;t<count;t++)emitPixels(matrix,out,grid,batch.axes[t],batch.counts[t],batch.samples[t],color);
                }
            }
            complete=true;
            }finally{cachedValid=complete&&recording;if(!complete)hasKey=false;recording=false;WhipRenderDiagnostics.vertices(emitted);WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.FLAME_SHELL,started);}
        }
        private void emitPixels(Matrix4f matrix,FlameVertexBatch out,WorldGrid grid,int axis,int n,float[] samples,int color){
            int u=(axis+1)%3,v=(axis+2)%3;
            for(int j=0;j<n;j++){
                int i=j*6,alpha=Math.round(samples[i+4]);if(alpha<1)continue;
                float half=samples[i+3]*.5f;
                for(int k=0;k<4;k++){
                    float du=k==0||k==3?-half:half,dv=k<2?-half:half;
                    float x=samples[i]+(u==0?du:v==0?dv:0),y=samples[i+1]+(u==1?du:v==1?dv:0),z=samples[i+2]+(u==2?du:v==2?dv:0);
                    grid.toLocal(x,y,z,scratch);
                    vertex(matrix,out,scratch.x,scratch.y,scratch.z,color,alpha);
                }
            }
        }
    }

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
    static final class Frame implements AutoCloseable {
        final int detail;
        private final boolean spatial;
        private SampleBatch sampleBatch;
        private FlameVertexBatch writer;
        void begin(VertexConsumer out){
            writer=new FlameVertexBatch(out,spatial);
            if(spatial){SampleBatch reusable=SAMPLE_SCRATCH.get();sampleBatch=reusable.busy?new SampleBatch():reusable;sampleBatch.busy=true;}
        }
        void finish(){if(writer!=null)writer.finish();}
        @Override public void close(){try{if(writer!=null)writer.close();}finally{if(sampleBatch!=null)sampleBatch.busy=false;}}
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
            int i=0;for(Shell shell:shells){if(detail==2||shell.primary)shell.draw(stack,writer,sampleBatch,up,drag,view,clock,seed+part*2.399963+i*.719,detail,grid);i++;}
        }
    }
}
