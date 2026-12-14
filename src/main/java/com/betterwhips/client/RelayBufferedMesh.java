package com.betterwhips.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Arrays;

final class RelayBufferedMesh {
    private final RelayRig rig;
    private final int[] cornerShade, boneA, boneB, counts, faceBone;
    private final int stride;
    private final float[] bounds;
    private final boolean[] outside;
    private final Matrix4f clipJoint=new Matrix4f();
    private final float[] u, v, source;
    private final float[] model, transformed, colors;
    private final int[] light, modelVersion, positionStamp, shadeStamp, boneVersion;
    private final Matrix4f[] previousBones;
    private final boolean[] visible;
    private final Vector3f p=new Vector3f(), q=new Vector3f(), normal=new Vector3f();
    private int epoch;

    RelayBufferedMesh(RelayRig rig) {
        this(rig,rig.vertices,rig.indices,rig.counts,3);
    }

    private static ByteBuffer readBlock(DataInputStream in,int size)throws IOException {
        byte[] bytes=in.readNBytes(size);
        if(bytes.length!=size)throw new IOException("Incomplete relay mesh");
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    static RelayBufferedMesh load(RelayRig rig,String asset)throws IOException {
        try(var in=new DataInputStream(new BufferedInputStream(RelayRig.asset("relay/"+asset+".mesh")))){
            if(in.readInt()!=0x524c5131)throw new IOException("Invalid relay mesh");
            int nv=in.readInt(),ni=in.readInt(),ng=in.readInt();
            if(nv<1||nv>rig.vertices.limit()/32||ni<1||ni>rig.indices.limit()/3||ni%4!=0||ng!=rig.groups.length)
                throw new IOException("Invalid relay mesh dimensions");
            int[] counts=new int[ng];int sum=0;
            for(int i=0;i<ng;i++){
                int group=in.readInt(),count=in.readInt();
                if(group!=rig.groups[i]||count<0||count%4!=0||count>ni-sum)throw new IOException("Invalid relay mesh group");
                counts[i]=count;sum+=count;
            }
            if(sum!=ni)throw new IOException("Invalid relay mesh index count");
            ByteBuffer raw=readBlock(in,nv*32),faces=readBlock(in,ni*4);
            for(int i=0;i<ni;i++){int v=faces.getInt(i*4);if(v<0||v>=nv)throw new IOException("Invalid relay mesh index");}
            if(in.read()!=-1)throw new IOException("Unexpected relay mesh data");
            return new RelayBufferedMesh(rig,raw,faces,counts,4);
        }
    }

    private RelayBufferedMesh(RelayRig rig,ByteBuffer raw,ByteBuffer faces,int[] counts,int stride) {
        this.rig=rig;this.counts=counts;this.stride=stride;
        int n=raw.limit()/32;
        int corners=faces.limit()/4;
        cornerShade=new int[corners];u=new float[corners];v=new float[corners];
        int[] vertexShade=new int[n];Arrays.fill(vertexShade,-1);
        float[] points=new float[n*4];
        int[] jointsA=new int[n],jointsB=new int[n];
        int capacity=1;
        while(capacity<n*2)capacity<<=1;
        int[] table=new int[capacity];
        int size=0,mask=capacity-1;
        for(int i=0;i<corners;i++){
            int vertex=faces.getInt(i*4),at=vertex*32;
            u[i]=raw.getFloat(at+12);v[i]=raw.getFloat(at+16);
            if(vertexShade[vertex]>=0){cornerShade[i]=vertexShade[vertex];continue;}
            float x=raw.getFloat(at),y=raw.getFloat(at+4),z=raw.getFloat(at+8),w=raw.getFloat(at+28);
            int a=(int)raw.getFloat(at+20),b=w<1?(int)raw.getFloat(at+24):0;
            int h=Float.floatToRawIntBits(x);
            h=31*h+Float.floatToRawIntBits(y);h=31*h+Float.floatToRawIntBits(z);
            h=31*h+Float.floatToRawIntBits(w);h=31*h+a;h=31*h+b;
            h^=h>>>16;h*=0x7feb352d;h^=h>>>15;h*=0x846ca68b;h^=h>>>16;
            int slot=h&mask,point;
            while(true){
                int entry=table[slot];
                if(entry==0){
                    point=size++;
                    int s=point*4;
                    points[s]=x;points[s+1]=y;points[s+2]=z;points[s+3]=w;
                    jointsA[point]=a;jointsB[point]=b;table[slot]=point+1;
                    break;
                }
                point=entry-1;
                int s=point*4;
                if(jointsA[point]==a&&jointsB[point]==b&&same(points[s],x)&&same(points[s+1],y)
                        &&same(points[s+2],z)&&same(points[s+3],w))break;
                slot=(slot+1)&mask;
            }
            cornerShade[i]=vertexShade[vertex]=point*2+(v[i]>=.1875f&&v[i]<.3125f?1:0);
        }
        source=Arrays.copyOf(points,size*4);
        boneA=Arrays.copyOf(jointsA,size);boneB=Arrays.copyOf(jointsB,size);
        model=new float[size*3];transformed=new float[size*3];
        colors=new float[size*6];light=new int[size*2];
        modelVersion=new int[size];positionStamp=new int[size];shadeStamp=new int[size*2];
        boneVersion=new int[rig.count];previousBones=new Matrix4f[rig.count];visible=new boolean[rig.count];
        for(int i=0;i<rig.count;i++)previousBones[i]=new Matrix4f();
        outside=new boolean[rig.count];bounds=new float[rig.count*6];
        for(int i=0;i<rig.count;i++){
            Arrays.fill(bounds,i*6,i*6+3,Float.POSITIVE_INFINITY);
            Arrays.fill(bounds,i*6+3,i*6+6,Float.NEGATIVE_INFINITY);
        }
        for(int i=0;i<size;i++)if(source[i*4+3]==1){
            int b=boneA[i]*6;
            for(int d=0;d<3;d++){
                float x=source[i*4+d];bounds[b+d]=Math.min(bounds[b+d],x);bounds[b+d+3]=Math.max(bounds[b+d+3],x);
            }
        }
        faceBone=new int[corners/stride];Arrays.fill(faceBone,-1);
        for(int t=0;t<corners;t+=stride){
            int p0=cornerShade[t]>>>1,b=boneA[p0];boolean rigid=true;
            for(int j=0;j<stride;j++){
                int p1=cornerShade[t+j]>>>1;
                if(source[p1*4+3]!=1||boneA[p1]!=b){rigid=false;break;}
            }
            if(rigid)faceBone[t/stride]=b;
        }
    }

    private static boolean same(float a,float b){return Float.floatToRawIntBits(a)==Float.floatToRawIntBits(b);}

    private void begin(){
        if(epoch==Integer.MAX_VALUE){
            Arrays.fill(modelVersion,0);Arrays.fill(positionStamp,0);Arrays.fill(shadeStamp,0);
            epoch=0;
        }
        epoch++;
        for(int i=0;i<rig.count;i++){
            Matrix4f joint=rig.world[i];
            if(epoch==1||!previousBones[i].equals(joint)){
                previousBones[i].set(joint);boneVersion[i]=epoch;
                visible[i]=!(joint.m00()*joint.m00()+joint.m01()*joint.m01()+joint.m02()*joint.m02()<1e-7);
            }
        }
    }

    private void cull(Matrix4f clip){
        Arrays.fill(outside,false);
        if(clip==null||!clip.isFinite())return;
        for(int b=0;b<rig.count;b++){
            int i=b*6;if(!Float.isFinite(bounds[i]))continue;
            Matrix4f m=clip.mul(rig.world[b],clipJoint);
            if(!m.isFinite())continue;
            float x=(bounds[i]+bounds[i+3])*.5f,y=(bounds[i+1]+bounds[i+4])*.5f,z=(bounds[i+2]+bounds[i+5])*.5f;
            float dx=(bounds[i+3]-bounds[i])*.5f,dy=(bounds[i+4]-bounds[i+1])*.5f,dz=(bounds[i+5]-bounds[i+2])*.5f;
            for(int plane=0;plane<4;plane++){
                float sign=(plane&1)==0?1:-1;boolean horizontal=plane<2;
                float a=m.m03()*1.25f+sign*(horizontal?m.m00():m.m01());
                float c=m.m13()*1.25f+sign*(horizontal?m.m10():m.m11());
                float d=m.m23()*1.25f+sign*(horizontal?m.m20():m.m21());
                float w=m.m33()*1.25f+sign*(horizontal?m.m30():m.m31());
                if(a*x+c*y+d*z+w+Math.abs(a)*dx+Math.abs(c)*dy+Math.abs(d)*dz<-.01f){outside[b]=true;break;}
            }
        }
    }

    private int position(int point,Matrix4f pose){
        int o=point*3;
        if(positionStamp[point]==epoch)return o;
        int s=point*4,a=boneA[point],b=boneB[point];
        float w=source[s+3];
        int version=w<1?Math.max(boneVersion[a],boneVersion[b]):boneVersion[a];
        if(modelVersion[point]!=version){
            float x=source[s],y=source[s+1],z=source[s+2];
            rig.world[a].transformPosition(x,y,z,p);
            if(w<1)p.lerp(rig.world[b].transformPosition(x,y,z,q),1-w);
            model[o]=p.x;model[o+1]=p.y;model[o+2]=p.z;
            modelVersion[point]=version;
        }
        pose.transformPosition(model[o],model[o+1],model[o+2],p);
        transformed[o]=p.x;transformed[o+1]=p.y;transformed[o+2]=p.z;
        positionStamp[point]=epoch;
        return o;
    }

    private void shade(int index,float shieldAge,float shieldPower,float consume){
        if(shadeStamp[index]==epoch)return;
        int point=index>>>1;
        float y=source[point*4+1];
        boolean energy=(index&1)!=0;
        float shell=Math.abs(rig.pulse[boneA[point]]);
        float wave=energy&&shell==0?Math.max(0,1-Math.abs(y-rig.sweep)/.093f):0;
        float tint=shell>0?.63f+.37f*shell:energy?.9f+.10f*wave:1;
        int packed=shell>0?LightTexture.pack(9+Math.round(6*shell),10+Math.round(5*shell)):
                energy?LightTexture.pack(10+Math.round(5*wave),12+Math.round(3*wave)):LightTexture.pack(10,13);
        float red=tint,green=tint,blue=tint;
        if(shieldPower>0){
            float phase=y*2.4f-shieldAge;
            float strength=shieldPower*(.20f+.38f*Math.max(0,1-6*Math.abs(phase-Math.round(phase))));
            red*=1-strength*consume;green*=1-strength*(1-consume);blue*=1-strength*.62f;
            packed=LightTexture.FULL_BRIGHT;
        }
        int c=index*3;
        colors[c]=red;colors[c+1]=green;colors[c+2]=blue;light[index]=packed;
        shadeStamp[index]=epoch;
    }

    private void emit(VertexConsumer out,int corner,int pos,int index){
        int c=index*3;
        out.vertex(transformed[pos],transformed[pos+1],transformed[pos+2],colors[c],colors[c+1],colors[c+2],1,
                u[corner],v[corner],OverlayTexture.NO_OVERLAY,light[index],normal.x,normal.y,normal.z);
    }

    private void depth(VertexConsumer out,int corner,int pos){
        out.vertex(transformed[pos],transformed[pos+1],transformed[pos+2],1,1,1,1,
                u[corner],v[corner],OverlayTexture.NO_OVERLAY,LightTexture.FULL_BRIGHT,normal.x,normal.y,normal.z);
    }

    void draw(VertexConsumer out,Matrix4f pose,int clip,float shieldAge,float shieldPower,float consume,Matrix4f view,boolean shadow){
        begin();cull(view);
        int start=0,emitted=0,culled=0;
        for(int k=0;k<rig.groups.length;k++){
            int group=rig.groups[k],stop=start+counts[k];
            if(clip>=12||group==0||group==(clip>=6?2:1)){
                for(int t=start;t<stop;t+=stride){
                    int a=cornerShade[t],b=cornerShade[t+1],c=cornerShade[t+2];
                    if(group!=0&&!visible[boneA[a>>>1]])continue;
                    int joint=faceBone[t/stride];
                    if(joint>=0&&outside[joint]){culled+=4;continue;}
                    int i=position(a>>>1,pose),j=position(b>>>1,pose),l=position(c>>>1,pose);
                    float x=transformed[i],y=transformed[i+1],z=transformed[i+2];
                    normal.set(transformed[j]-x,transformed[j+1]-y,transformed[j+2]-z)
                            .cross(q.set(transformed[l]-x,transformed[l+1]-y,transformed[l+2]-z));
                    if(normal.lengthSquared()<1.e-20f)continue;
                    normal.normalize();
                    if(shadow){
                        depth(out,t,i);depth(out,t+1,j);depth(out,t+2,l);
                        depth(out,t+3,stride==4?position(cornerShade[t+3]>>>1,pose):l);
                        emitted+=4;
                        continue;
                    }
                    shade(a,shieldAge,shieldPower,consume);
                    shade(b,shieldAge,shieldPower,consume);
                    shade(c,shieldAge,shieldPower,consume);
                    emit(out,t,i,a);emit(out,t+1,j,b);emit(out,t+2,l,c);
                    if(stride==4){
                        int d=cornerShade[t+3];shade(d,shieldAge,shieldPower,consume);
                        emit(out,t+3,position(d>>>1,pose),d);
                    }else emit(out,t+2,l,c);
                    emitted+=4;
                }
            }
            start=stop;
        }
        WhipRenderDiagnostics.relayVertices(emitted,culled);
    }
}
