package com.betterwhips.client;

import com.mojang.blaze3d.vertex.*;
import com.betterwhips.client.mixin.WhipBufferFormatAccessor;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.joml.Vector4f;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class WorldEffectPixels implements VertexConsumer {
    private static final int MAX_PIXELS=12288, MAX_FACES=12288, MAX_FACE_PIXELS=128;
    private final VertexConsumer target;
    private final boolean textured;
    private final Vec3 camera;
    private final WhipWorldRenderSpace.Capture hand;
    private final float[] xyz=new float[12], attrs=new float[24];
    private static final class Scratch {
        final float[] samples=new float[MAX_FACE_PIXELS*6];
        final double[] weights=new double[MAX_FACE_PIXELS*2];
        final Vector4f pos=new Vector4f();
        ByteBuffer data;
        boolean busy;
        ByteBuffer buffer(){
            if(data==null)data=ByteBuffer.allocateDirect(MAX_FACE_PIXELS*4*24).order(ByteOrder.nativeOrder());
            return data.clear();
        }
    }
    private static final ThreadLocal<Scratch> LOCAL=ThreadLocal.withInitial(Scratch::new);
    private final Scratch local=LOCAL.get();
    private final BufferBuilder bulk;
    private BufferBuilder compatible(VertexConsumer out){
        if(hand!=null||!(out instanceof BufferBuilder b)||!(out instanceof WhipBufferFormatAccessor a)
                ||!WhipRenderDiagnostics.bulkEnabled()||ShaderCompat.isShaderPackInUse())return null;
        VertexFormat format=textured?DefaultVertexFormat.POSITION_TEX_COLOR:DefaultVertexFormat.POSITION_COLOR;
        return b.building()&&a.betterWhips$format()==format&&format.getVertexSize()==(textured?24:16)
                &&a.betterWhips$mode()==VertexFormat.Mode.QUADS&&a.betterWhips$elementIndex()==0
                &&!a.betterWhips$indexOnly()?b:null;
    }
    private final float[] phase=new float[3];
    private final Vector3f temp=new Vector3f();
    private Matrix4f matrix;
    private int index, remaining=MAX_PIXELS, facesRemaining=MAX_FACES;
    private int r=255,g=255,b=255,a=255,dr=255,dg=255,db=255,da=255;
    private float u,v;

    static VertexConsumer world(VertexConsumer out,Vec3 camera,boolean textured) {
        return new WorldEffectPixels(out,camera,textured,null);
    }
    static VertexConsumer hand(VertexConsumer out,Vec3 camera,WhipWorldRenderSpace.Capture capture) {
        return new WorldEffectPixels(out,camera,false,capture);
    }
    private WorldEffectPixels(VertexConsumer out,Vec3 camera,boolean textured,WhipWorldRenderSpace.Capture hand) {
        target=out;this.camera=camera;this.textured=textured;this.hand=hand;bulk=compatible(out);

        phase[0]=phase(camera.x);phase[1]=phase(camera.y);phase[2]=phase(camera.z);
    }
    private static float phase(double x){return (float)(x-Math.floor(x/16.0)*16.0);}
    @Override public VertexConsumer vertex(Matrix4f m,float x,float y,float z) {
        matrix=m;
        if(hand!=null){
            m.transformPosition(temp.set(x,y,z));
            Vec3 p=hand.toWorld(new Vec3(temp.x,temp.y,temp.z)).subtract(camera);
            return position(p.x,p.y,p.z);
        }
        return position(x,y,z);
    }
    @Override public VertexConsumer vertex(double x,double y,double z){return position(x,y,z);}
    private VertexConsumer position(double x,double y,double z){
        int i=index*3;xyz[i]=(float)x+phase[0];xyz[i+1]=(float)y+phase[1];xyz[i+2]=(float)z+phase[2];
        r=dr;g=dg;b=db;a=da;u=v=0;return this;
    }
    @Override public VertexConsumer color(int r,int g,int b,int a){this.r=r;this.g=g;this.b=b;this.a=a;return this;}
    @Override public VertexConsumer uv(float u,float v){this.u=u;this.v=v;return this;}
    @Override public VertexConsumer overlayCoords(int u,int v){return this;}
    @Override public VertexConsumer uv2(int u,int v){return this;}
    @Override public VertexConsumer normal(float x,float y,float z){return this;}
    @Override public void defaultColor(int r,int g,int b,int a){dr=r;dg=g;db=b;da=a;}
    @Override public void unsetDefaultColor(){dr=dg=db=da=255;}
    @Override public void endVertex(){
        int i=index*6;attrs[i]=r;attrs[i+1]=g;attrs[i+2]=b;attrs[i+3]=a;attrs[i+4]=u;attrs[i+5]=v;
        if(++index!=4)return;
        index=0;
        if(remaining<=0)return;
        long started=WhipRenderDiagnostics.start();
        int before=remaining;
        Scratch scratch=local.busy?new Scratch():local;
        scratch.busy=true;
        try{triangle(0,1,2,scratch);triangle(0,2,3,scratch);}
        finally{
            scratch.busy=false;
            WhipRenderDiagnostics.vertices((before-remaining)*4);
            WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.EFFECT_PIXELS,started);
        }
    }
    private void triangle(int ia,int ib,int ic,Scratch scratch){
        float[] samples=scratch.samples;
        if(remaining<=0 || facesRemaining--<=0 || Math.max(attrs[ia*6+3],Math.max(attrs[ib*6+3],attrs[ic*6+3]))<1)return;
        int A=ia*3,B=ib*3,C=ic*3;
        int axis=FlameSpatialPatch.triangleAxis(xyz,A,B,C),u=(axis+1)%3,v=(axis+2)%3;
        double au=xyz[A+u],av=xyz[A+v],bu=xyz[B+u]-au,bv=xyz[B+v]-av,cu=xyz[C+u]-au,cv=xyz[C+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return;
        int ai=ia*6,bi=ib*6,ci=ic*6;
        boolean flat=true;
        for(int k=0;k<3;k++)if(attrs[ai+k]!=attrs[bi+k]||attrs[ai+k]!=attrs[ci+k]){flat=false;break;}
        double[] weights=flat&&!textured?null:scratch.weights;
        int n=WorldFlamePixels.sampleEffect(xyz,A,B,C,axis,(int)attrs[ia*6+3],(int)attrs[ib*6+3],(int)attrs[ic*6+3],samples,MAX_FACE_PIXELS,weights);

        ByteBuffer bytes=bulk!=null&&Math.min(n,remaining)>=8?scratch.buffer():null;
        for(int j=0;j<n&&remaining>0;j++){
            int i=j*6;int alpha=clamp(samples[i+4]);if(alpha==0)continue;
            double s=0,t=0,q=1;
            if(weights!=null){
                s=weights[j*2];t=weights[j*2+1];
                if(Double.isNaN(s)){
                    double pu=samples[i+u]-au,pv=samples[i+v]-av;
                    s=(pu*cv-pv*cu)/det;t=(bu*pv-bv*pu)/det;
                }
                s=Math.max(0,Math.min(1,s));t=Math.max(0,Math.min(1-s,t));q=1-s-t;
            }
            int red=flat?clamp(attrs[ai]):color(ia,ib,ic,0,q,s,t);
            int green=flat?clamp(attrs[ai+1]):color(ia,ib,ic,1,q,s,t);
            int blue=flat?clamp(attrs[ai+2]):color(ia,ib,ic,2,q,s,t);
            float tu=0,tv=0;
            if(textured){tu=(float)interp(ia,ib,ic,4,q,s,t);tv=(float)interp(ia,ib,ic,5,q,s,t);}
            int packed=bytes==null?0:FlameVertexBatch.rgba(red<<16|green<<8|blue,alpha);
            float half=samples[i+3]*.5f;
            for(int k=0;k<4;k++){
                float du=k==0||k==3?-half:half,dv=k<2?-half:half;
                float x=samples[i]+(u==0?du:v==0?dv:0)-phase[0];
                float y=samples[i+1]+(u==1?du:v==1?dv:0)-phase[1];
                float z=samples[i+2]+(u==2?du:v==2?dv:0)-phase[2];
                if(bytes!=null){
                    Vector4f pos=scratch.pos.set(x,y,z,1);
                    if(matrix!=null)matrix.transform(pos);
                    bytes.putFloat(pos.x).putFloat(pos.y).putFloat(pos.z);
                    if(textured)bytes.putFloat(tu).putFloat(tv);
                    bytes.putInt(packed);
                    continue;
                }
                VertexConsumer out;
                if(hand!=null){hand.toVertex(camera.x+x,camera.y+y,camera.z+z,temp);out=target.vertex(temp.x,temp.y,temp.z);}
                else out=matrix==null?target.vertex(x,y,z):target.vertex(matrix,x,y,z);
                if(textured)out.uv(tu,tv);
                out.color(red,green,blue,alpha).endVertex();
            }
            remaining--;
        }
        if(bytes!=null&&bytes.position()>0){
            int count=bytes.position()/(textured?24:16);
            bulk.putBulkData(bytes.flip());
            WhipRenderDiagnostics.bulkVertices(count);
        }
    }
    private int color(int a,int b,int c,int channel,double q,double s,double t){
        float v=attrs[a*6+channel];
        if(v==attrs[b*6+channel]&&v==attrs[c*6+channel])return clamp(v);
        return clamp(interp(a,b,c,channel,q,s,t));
    }
    private double interp(int a,int b,int c,int channel,double q,double s,double t){return q*attrs[a*6+channel]+s*attrs[b*6+channel]+t*attrs[c*6+channel];}
    private static int clamp(double v){return (int)Math.max(0,Math.min(255,Math.round(v)));}
}
