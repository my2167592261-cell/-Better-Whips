package com.betterwhips.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.List;

final class SoftWhipSeams {
    private static final float EPS=.00035f;
    private record Edge(float[] a,float[] b,float nx,float ny,float nz,float du,float dv) {
        float z(){return (a[2]+b[2])*.5f;}
        float x(){return (a[0]+b[0])*.5f;}
        float y(){return (a[1]+b[1])*.5f;}
    }
    private record Pair(Edge end,Edge start,boolean reverse) {}
    static final class Builder {
        private final List<Edge> edges=new ArrayList<>();
        void face(float[][] vertices,float nx,float ny,float nz) {
            if(Math.abs(nz)>.85f)return;
            float u=0,v=0;for(float[] p:vertices){u+=p[3];v+=p[4];}
            u/=vertices.length;v/=vertices.length;
            for(int i=0;i<vertices.length;i++) {
                float[] a=vertices[i],b=vertices[(i+1)%vertices.length];
                float dx=a[0]-b[0],dy=a[1]-b[1],dz=a[2]-b[2];
                float cross=dx*dx+dy*dy;
                if(cross<1e-10f||dz*dz>cross*.75f)continue;
                edges.add(new Edge(a,b,nx,ny,nz,u-(a[3]+b[3])*.5f,v-(a[4]+b[4])*.5f));
            }
        }
        Profile build(double length) {
            List<Edge> start=new ArrayList<>(),end=new ArrayList<>();
            float tolerance=(float)Math.max(.012,Math.min(.04,length*.30));
            for(Edge e:edges){
                if(Math.abs(e.z())<=tolerance)start.add(e);
                if(Math.abs(e.z()+length)<=tolerance)end.add(e);
            }
            return new Profile(start.toArray(Edge[]::new),end.toArray(Edge[]::new));
        }
    }
    static final class Profile {
        private final Edge[] start,end;
        private Profile(Edge[] start,Edge[] end){this.start=start;this.end=end;}
    }
    static final class Chain {
        private final Pair[][] links;
        Chain(Profile[] profiles) {
            links=new Pair[profiles.length][];
            links[0]=new Pair[0];
            for(int i=1;i<profiles.length;i++){
                Profile a=profiles[i-1],b=profiles[i];
                List<Pair> pairs=new ArrayList<>();
                boolean[] used=new boolean[b.start.length];
                for(Edge e:a.end){
                    int best=-1;float score=Float.POSITIVE_INFINITY;
                    for(int j=0;j<b.start.length;j++){
                        if(used[j])continue;
                        Edge f=b.start[j];float dot=e.nx*f.nx+e.ny*f.ny+e.nz*f.nz;
                        if(dot<.2f)continue;
                        float dx=e.x()-f.x(),dy=e.y()-f.y();
                        float value=dx*dx+dy*dy+(1-dot)*.003f;
                        if(value<score){score=value;best=j;}
                    }
                    if(best<0)continue;
                    Edge f=b.start[best];used[best]=true;
                    boolean reverse=distance2(e.a,f.b)+distance2(e.b,f.a)<distance2(e.a,f.a)+distance2(e.b,f.b);
                    pairs.add(new Pair(e,f,reverse));
                }
                links[i]=pairs.toArray(Pair[]::new);
            }
        }
        Cursor cursor(){return new Cursor(this);}
    }
    static final class Cursor {
        private final Chain chain;
        private final Matrix4f previous=new Matrix4f();
        private final Matrix3f previousNormal=new Matrix3f();
        private final Vector3f a=new Vector3f(),b=new Vector3f(),c=new Vector3f(),d=new Vector3f();
        private final Vector3f tangent=new Vector3f(),nextTangent=new Vector3f(),normal=new Vector3f(),temp=new Vector3f();
        private final Vector3f n0=new Vector3f(),n1=new Vector3f();
        private int previousIndex=-2,previousLight;
        private Cursor(Chain chain){this.chain=chain;}
        void draw(int index,PoseStack stack,VertexConsumer out,int light,int overlay,int red,int green,int blue,int alpha) {
            if(index<0||index>=chain.links.length)return;
            var pose=stack.last();Matrix4f current=pose.pose();Matrix3f currentNormal=pose.normal();
            if(index==previousIndex+1&&index>0){
                previous.transformDirection(tangent.set(0,0,-1)).normalize();
                current.transformDirection(nextTangent.set(0,0,-1)).normalize();
                tangent.add(nextTangent);
                if(tangent.lengthSquared()>.0001f){
                    tangent.normalize();
                    for(Pair p:chain.links[index]){
                        Edge e=p.end,f=p.start;
                        float[] fa=p.reverse?f.b:f.a,fb=p.reverse?f.a:f.b;
                        transform(previous,e.a,a);transform(previous,e.b,b);
                        transform(current,fb,c);transform(current,fa,d);
                        float ga=temp.set(d).sub(a).dot(tangent),gb=temp.set(c).sub(b).dot(tangent);
                        if(ga<=EPS&&gb<=EPS)continue;
                        if(ga<=EPS)d.set(a);
                        if(gb<=EPS)c.set(b);
                        normal.set(b).sub(a).cross(temp.set(d).sub(a));
                        if(normal.lengthSquared()<1e-12f)normal.set(c).sub(b).cross(temp.set(a).sub(b));
                        if(normal.lengthSquared()<1e-12f)continue;
                        normal.normalize();
                        previousNormal.transform(n0.set(e.nx,e.ny,e.nz)).normalize();
                        currentNormal.transform(n1.set(f.nx,f.ny,f.nz)).normalize();
                        boolean flip=normal.dot(temp.set(n0).add(n1))<0;
                        if(flip)normal.negate();
                        float uvScale=Math.min(1,Math.max(.08f,Math.max(ga,gb)*16));
                        if(flip){
                            emit(out,a,e.a[3],e.a[4],previousLight,overlay,red,green,blue,alpha,normal);
                            emit(out,d,e.a[3]+e.du*uvScale,e.a[4]+e.dv*uvScale,light,overlay,red,green,blue,alpha,normal);
                            emit(out,c,e.b[3]+e.du*uvScale,e.b[4]+e.dv*uvScale,light,overlay,red,green,blue,alpha,normal);
                            emit(out,b,e.b[3],e.b[4],previousLight,overlay,red,green,blue,alpha,normal);
                        }else{
                            emit(out,a,e.a[3],e.a[4],previousLight,overlay,red,green,blue,alpha,normal);
                            emit(out,b,e.b[3],e.b[4],previousLight,overlay,red,green,blue,alpha,normal);
                            emit(out,c,e.b[3]+e.du*uvScale,e.b[4]+e.dv*uvScale,light,overlay,red,green,blue,alpha,normal);
                            emit(out,d,e.a[3]+e.du*uvScale,e.a[4]+e.dv*uvScale,light,overlay,red,green,blue,alpha,normal);
                        }
                    }
                }
            }
            previous.set(current);previousNormal.set(currentNormal);previousIndex=index;previousLight=light;
        }
    }
    private static float distance2(float[] a,float[] b){float x=a[0]-b[0],y=a[1]-b[1];return x*x+y*y;}
    private static void transform(Matrix4f m,float[] p,Vector3f out){m.transformPosition(out.set(p[0],p[1],p[2]));}
    private static void emit(VertexConsumer out,Vector3f p,float u,float v,int light,int overlay,int red,int green,int blue,int alpha,Vector3f normal){
        out.vertex(p.x,p.y,p.z).color(red,green,blue,alpha).uv(u,v).overlayCoords(overlay).uv2(light).normal(normal.x,normal.y,normal.z).endVertex();
    }
}
