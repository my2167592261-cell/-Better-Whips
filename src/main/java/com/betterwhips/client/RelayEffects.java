package com.betterwhips.client;

import com.betterwhips.relay.RelayMotion;
import net.minecraft.world.entity.LivingEntity;
import static com.betterwhips.relay.RelayNet.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import java.io.*;
import static java.lang.Math.*;

final class RelayEffects {
    private static RelayEffects instance;
    private static boolean unavailable;
    static RelayEffects get(){
        if(instance==null&&!unavailable){
            try{instance=new RelayEffects();}
            catch(IOException|RuntimeException e){unavailable=true;LogUtils.getLogger().error("Relay FX file",e);}
        }
        return instance;
    }
    private static ResourceLocation tex(String s){return new ResourceLocation("better_whips","textures/relay/"+s+".png");}
    private static float[] read(DataInputStream d,int count)throws IOException{
        float[] x=new float[count];for(int i=0;i<count;i++)x[i]=d.readFloat();return x;
    }
    private static final class Track {
        final int length,width;
        final float[] keys,output;
        Track(DataInputStream d,int size)throws IOException{
            this(d,size,false);
        }
        Track(DataInputStream d,int size,boolean packed)throws IOException{
            length=d.readInt();width=size;
            if(length<1 || length>512)throw new IOException("Invalid FX clip length");
            if(packed){
                keys=new float[size*length];
                for(int i=0;i<keys.length;i++) keys[i]=d.readShort()/8192f;
            } else keys=read(d,size*length);
            output=new float[width];
        }
        float[] sample(double u){
            double at=max(0,min(1,u))*(length-1);
            int i=(int)at,j=min(i+1,length-1);
            float f=(float)(at-i);
            for(int k=0;k<width;k++)output[k]=keys[i*width+k]*(1-f)+keys[j*width+k]*f;
            return output;
        }
    }
    private static final class Mesh{
        final int count;
        final float[] uv,view;
        final int[] index;
        final RenderType type;
        final Vector3f p=new Vector3f();
        Mesh(DataInputStream d,String name)throws IOException{
            count=d.readInt();index=new int[d.readInt()];
            for(int i=0;i<index.length;i++)index[i]=d.readUnsignedShort();
            uv=read(d,count*2);view=new float[count*3];type=RenderType.entityTranslucentEmissive(tex(name));
        }
        void draw(Matrix4f pose,MultiBufferSource buffers,float[] positions,float alpha){
            if(alpha<.02f)return;
            VertexConsumer dst=buffers.getBuffer(type);
            for(int i=0;i<view.length;i+=3){
                pose.transformPosition(positions[i],positions[i+1],positions[i+2],p);
                view[i]=p.x;view[i+1]=p.y;view[i+2]=p.z;
            }
            for(int i=0;i<index.length;i+=3)for(int k=0;k<4;k++){
                int v=index[i+min(2,k)];
                dst.vertex(view[v*3],view[v*3+1],view[v*3+2],1,1,1,alpha,uv[v*2],uv[v*2+1],OverlayTexture.NO_OVERLAY,LightTexture.FULL_BRIGHT,0,1,0);
            }
        }
    }
    private static final class Form {
        final Mesh armor,crest;
        final float[] horns;
        final Track[] returns=new Track[8],w=new Track[12];
        Form(DataInputStream d,int i)throws IOException{

            int vertices=d.readInt(),indices=d.readInt();
            d.skipNBytes(2L*indices+20L*vertices);
            for(int n=0;n<5;n++)d.skipNBytes(48L*d.readInt());
            for(int n=0;n<returns.length;n++)returns[n]=new Track(d,15);
            armor=new Mesh(d,"light"+i);
            for(int n=0;n<w.length;n++)w[n]=new Track(d,armor.count*3,true);
            crest=new Mesh(d,"light"+i);horns=read(d,crest.count*3);
        }
    }
    private final Form[] forms=new Form[2];
    private final Mesh crown;
    private final float[] points;
    final MultiBufferSource.BufferSource world=MultiBufferSource.immediate(new BufferBuilder(65536));
    RelayEffects()throws IOException {
        try(var d=new DataInputStream(new BufferedInputStream(RelayRig.asset("relay/orb.bin")))){
            if(d.readInt()!=0x4D465832)throw new IOException("FX format");
            forms[0]=new Form(d,0);forms[1]=new Form(d,1);
            crown=new Mesh(d,"white");points=read(d,crown.count*3);
            if(d.read()!=-1)throw new IOException("Unexpected FX payload");
        }
    }

    private static float[] mix(float[] dst,float[] other,double weight) {
        float t=(float)max(0,min(1,weight));
        for(int i=0;i<dst.length;i++)dst[i]+=t*(other[i]-dst[i]);
        return dst;
    }
    private static double movement(LivingEntity player,float partial) {
        return RelayMotion.ease((player.walkAnimation.speed(partial)-.025)/.42);
    }
    private static float[] movingPair(Track[] tracks,int base,double phase,double walk){
        float[] a=tracks[base].sample(phase);
        return walk<=0?a:mix(a,tracks[base+1].sample(phase),walk);
    }

    private static double recoveryTime(RelayClient.State state,double now) {
        if(state.swinging(now)){
            var stroke=state.stroke;
            return stroke.action()==Q ? ((now-stroke.start())/stroke.duration()-.625)/.375 : -1;
        }
        return state.inside(now)?(now-state.realm.start())/16.:-1;
    }
    record Recovery(float[] transform, float weight) {}
    static Recovery recovery(LivingEntity p,RelayClient.State state,double now,float partial){
        if(state==null)return null;
        double phase=recoveryTime(state,now);
        if(phase<=0||phase>=1)return null;
        RelayEffects assets=get();
        if(assets==null)return null;
        var form=assets.forms[state.inside(now)?1:0];
        int clip=state.swinging(now)?0:4;
        double walk=movement(p,partial);
        float[] values=movingPair(form.returns,clip,phase,walk);
        if(state.barrier!=null) {
            double w=RelayMotion.ease((now-state.barrier.start())/5.);
            mix(values,movingPair(form.returns,clip+2,phase,walk),w);
        }
        return new Recovery(values,(float)(RelayMotion.ease(phase*6)*RelayMotion.ease((1-phase)*5)));
    }
    void shield(Matrix4f pose,int mode,LivingEntity player,float partial,double now,double age,float strength){
        forms[mode].armor.draw(pose,world,sampleBody(mode,player,partial,now,age),strength);
    }
    void surface(RelayVfx bank,int mode,LivingEntity player,float partial,double now,double age){
        var mesh=forms[mode].armor;
        bank.upload(sampleBody(mode,player,partial,now,age),mesh.uv,mesh.index);
    }
    private float[] sampleBody(int mode,LivingEntity player,float partial,double now,double age){
        var form=forms[mode];
        Track[] clips=form.w;
        double walk=movement(player,partial);
        double stride=player.walkAnimation.position(partial)*.106;
        float[] body=clips[1].sample((age-12)/68.);
        if(walk>0)mix(body,clips[2].sample(stride-floor(stride)),walk);
        if(age<18)mix(body,clips[3].sample((age-9)/9.),RelayMotion.ease((18-age)/5.));
        if(age<12)mix(body,clips[0].sample(age/12.),RelayMotion.ease((12-age)/3.));
        var state=RelayClient.of(player);
        if(state!=null){
            double u=recoveryTime(state,now);
            if(state.swinging(now)&&state.stroke.action()==Q){
                double t=(now-state.stroke.start())/state.stroke.duration();
                double f=t<=.5?t*24/13.:(24+(t-.5)*16)/26.;
                mix(body,clips[6].sample(f),RelayMotion.ease(t*6)*RelayMotion.ease((.7-t)*12));
            }else if(state.mark!=null){
                double t=(now-state.mark.start())/state.mark.duration();
                mix(body,clips[7].sample(t),RelayMotion.ease(t*5));
            }
            if(u>=0&&u<1){
                int first=state.swinging(now)?8:10;
                float[] recovery=movingPair(clips,first,u,walk);
                mix(body,recovery,RelayMotion.ease(u*8)*RelayMotion.ease((1-u)*4));
            }
        }
        return body;
    }
    void exitSurface(RelayVfx bank,int mode,Frame event,double t){
        var form=forms[mode];
        boolean heal=event.action()==HEAL, shattered=!heal&&event.value()>0;
        var positions=form.w[heal?5:4].sample(shattered?1-pow(1-t,3):t);
        bank.upload(positions,form.armor.uv,form.armor.index);
    }
    void shieldExit(Matrix4f pose,int mode,Frame event,double t){
        var form=forms[mode];
        boolean heal=event.action()==HEAL;
        boolean shattered=!heal&&event.value()>0;

        double phase=shattered?1-pow(1-t,3):t;
        float[] body=form.w[heal?5:4].sample(phase);
        float opacity=(float)(1-RelayMotion.ease(shattered?t*1.65:t));
        form.armor.draw(pose,world,body,opacity);
    }
    void crest(Matrix4f pose,int mode,float alpha){
        Form form=forms[mode];
        form.crest.draw(pose,world,form.horns,alpha);
        if(mode==1)crown.draw(pose,world,points,alpha);
    }
}
