package com.betterwhips.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Quad adapter for selected effects only. Rasterizes animated surfaces into
 * the same axis-aligned, independently depth-positioned squares as the flame.
 * No screen capture, volume cubes, or change to the underlying motion. */
final class WorldEffectPixels implements VertexConsumer {
    private static final int MAX_PIXELS=12288, MAX_FACES=12288, MAX_FACE_PIXELS=128;
    private final VertexConsumer target;
    private final boolean textured;
    private final Vec3 camera;
    private final WhipWorldRenderSpace.Capture hand;
    private final float[] xyz=new float[12], attrs=new float[24], samples=new float[MAX_FACE_PIXELS*6];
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
        target=out;this.camera=camera;this.textured=textured;this.hand=hand;
        // Camera-relative values avoid float precision loss far from spawn.
        // Modulo 16 preserves grid alignment even at the coarse safety LOD.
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
        if(++index==4){index=0;if(remaining>0){triangle(0,1,2);triangle(0,2,3);}}
    }
    private void triangle(int ia,int ib,int ic){
        if(remaining<=0 || facesRemaining--<=0 || Math.max(attrs[ia*6+3],Math.max(attrs[ib*6+3],attrs[ic*6+3]))<1)return;
        int A=ia*3,B=ib*3,C=ic*3;
        int axis=FlameSpatialPatch.triangleAxis(xyz,A,B,C),u=(axis+1)%3,v=(axis+2)%3;
        double au=xyz[A+u],av=xyz[A+v],bu=xyz[B+u]-au,bv=xyz[B+v]-av,cu=xyz[C+u]-au,cv=xyz[C+v]-av;
        double det=bu*cv-bv*cu;
        if(!Double.isFinite(det)||Math.abs(det)<1e-10)return;
        int n=WorldFlamePixels.sampleEffect(xyz,A,B,C,axis,(int)attrs[ia*6+3],(int)attrs[ib*6+3],(int)attrs[ic*6+3],samples,MAX_FACE_PIXELS);
        for(int j=0;j<n&&remaining>0;j++){
            int i=j*6;int alpha=clamp(samples[i+4]);if(alpha==0)continue;
            double pu=samples[i+u]-au,pv=samples[i+v]-av;
            double s=(pu*cv-pv*cu)/det,t=(bu*pv-bv*pu)/det;
            // A fallback center can be just outside a microscopic triangle.
            s=Math.max(0,Math.min(1,s));t=Math.max(0,Math.min(1-s,t));double q=1-s-t;
            int red=clamp(interp(ia,ib,ic,0,q,s,t)),green=clamp(interp(ia,ib,ic,1,q,s,t)),blue=clamp(interp(ia,ib,ic,2,q,s,t));
            float tu=(float)interp(ia,ib,ic,4,q,s,t),tv=(float)interp(ia,ib,ic,5,q,s,t);
            float half=samples[i+3]*.5f;
            for(int k=0;k<4;k++){
                float du=k==0||k==3?-half:half,dv=k<2?-half:half;
                float x=samples[i]+(u==0?du:v==0?dv:0)-phase[0];
                float y=samples[i+1]+(u==1?du:v==1?dv:0)-phase[1];
                float z=samples[i+2]+(u==2?du:v==2?dv:0)-phase[2];
                VertexConsumer out;
                if(hand!=null){Vec3 point=hand.toVertex(camera.add(x,y,z));out=target.vertex(point.x,point.y,point.z);}
                else out=matrix==null?target.vertex(x,y,z):target.vertex(matrix,x,y,z);
                if(textured)out.uv(tu,tv);
                out.color(red,green,blue,alpha).endVertex();
            }
            remaining--;
        }
    }
    private double interp(int a,int b,int c,int channel,double q,double s,double t){return q*attrs[a*6+channel]+s*attrs[b*6+channel]+t*attrs[c*6+channel];}
    private static int clamp(double v){return (int)Math.max(0,Math.min(255,Math.round(v)));}
}
