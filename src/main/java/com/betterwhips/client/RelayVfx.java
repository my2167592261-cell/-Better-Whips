package com.betterwhips.client;

import com.betterwhips.relay.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.*;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryUtil;
import java.io.*;
import java.nio.*;
import java.util.*;
import static org.lwjgl.opengl.GL32C.*;
import static com.betterwhips.relay.RelayNet.*;
import static com.betterwhips.relay.RelayRules.SIZE;
import static java.lang.Math.*;

final class RelayVfx {
    private static RelayVfx bank;
    private static boolean failed;

    private static final int STRIDE=20, BATCH=32;
    private static final Vec3 FORWARD=new Vec3(0,0,1);
    private final Map<String,List<Emitter>> systems=new HashMap<>();
    private final int[] images,first,size;
    private final int program,vao,vbo,bodyArray,bodyBuffer,scene;
    private final int inst,view,atlas,tiles,channel,edge,opt,reflection;
    private int sceneW,sceneH,bodyCount,shieldScan;
    static int shieldMap(){return bank==null||failed?0:bank.shieldScan;}
    private boolean copied,canCopy;
    private Camera camera;
    private Vec3 eye,beamEnd;
    private float partial;
    private final Matrix4f mat=new Matrix4f(),root=new Matrix4f(),body=new Matrix4f();
    private final float[] matrix=new float[16],key=new float[STRIDE];
    private final FloatBuffer batch=org.lwjgl.BufferUtils.createFloatBuffer(24*BATCH);
    private ByteBuffer skinBuffer;
    private final int[] extras=new int[2];

    private static int limit(int n,int max)throws IOException{
        if(n<0||n>max)throw new IOException("Invalid VFX count "+n);
        return n;
    }
    private static float[] read(DataInputStream d,int count)throws IOException{
        float[] a=new float[count];
        for(int i=0;i<count;i++)a[i]=d.readFloat();
        return a;
    }
    private static final class Particle {
        final float at,life;
        final float[] keys;
        Particle(DataInputStream d)throws IOException{
            at=d.readFloat();life=d.readFloat();
            int count=limit(d.readInt(),4096);
            if(count<2||!(life>0))throw new IOException("Invalid VFX curve");
            keys=read(d,count*STRIDE);
        }
        void sample(float sec,float[] dst){
            float t=(sec-at)/life;
            int l=0,h=keys.length/STRIDE-1;
            while(h-l>1){
                int m=(l+h)>>>1;
                if(t>=keys[m*STRIDE])l=m;else h=m;
            }
            l*=STRIDE;h*=STRIDE;
            float w=(t-keys[l])/(keys[h]-keys[l]);
            for(int i=1;i<STRIDE;i++)dst[i]=keys[l+i]+(keys[h+i]-keys[l+i])*w;
        }
    }
    private static final class Emitter {
        final String name;
        final int type,mesh,base,mult,mask,blend,flags;
        final float[] params;
        final Particle[] traces;
        final float maxLife,lastEmission;
        Emitter(DataInputStream d)throws IOException{
            name=d.readUTF();
            type=d.readInt();mesh=d.readInt();base=d.readInt();mult=d.readInt();mask=d.readInt();blend=d.readInt();flags=d.readInt();
            params=read(d,22);
            traces=new Particle[limit(d.readInt(),10000)];
            float life=0;
            for(int i=0;i<traces.length;i++){Particle p=traces[i]=new Particle(d);life=max(life,p.life);}
            maxLife=life;
            float end=0;
            for(Particle p:traces)end=Math.max(end,p.at+p.life);
            lastEmission=end;
        }
        int begin(float sec){
            int l=0,h=traces.length;
            while(l<h){
                int i=(l+h)>>>1;
                if(traces[i].at<sec-maxLife)l=i+1;else h=i;
            }
            return l;
        }
    }
    private static void layout(int array,int buffer){
        glBindVertexArray(array);glBindBuffer(GL_ARRAY_BUFFER,buffer);
        glVertexAttribPointer(0,3,GL_FLOAT,false,24,0L);
        glVertexAttribPointer(1,2,GL_FLOAT,false,24,12L);
        glVertexAttribPointer(2,4,GL_UNSIGNED_BYTE,true,24,20L);
        for(int i=0;i<3;i++)glEnableVertexAttribArray(i);
    }
    private static ByteBuffer bytes(DataInputStream d,int n)throws IOException{
        byte[] b=d.readNBytes(n);
        if(b.length!=n)throw new EOFException();
        return MemoryUtil.memAlloc(n).put(b).flip();
    }
    private RelayVfx()throws IOException{
        program=RelayGPU.program("vfx.vert","vfx.frag");
        glUseProgram(program);
        inst=uniform("instances[0]");view=uniform("viewProjection");atlas=uniform("atlas");tiles=uniform("tiling");
        channel=uniform("channels");edge=uniform("edges");opt=uniform("options");reflection=uniform("reflection");
        glUniform1i(uniform("diffuse"),0);glUniform1i(uniform("detail"),1);
        glUniform1i(uniform("mask"),2);glUniform1i(uniform("scene"),3);
        scene=RelayGPU.texture(false);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
        vao=glGenVertexArrays();vbo=glGenBuffers();
        bodyArray=glGenVertexArrays();bodyBuffer=glGenBuffers();
        layout(bodyArray,bodyBuffer);layout(vao,vbo);
        try(var d=new DataInputStream(new BufferedInputStream(RelayRig.asset("relay/skin13.vfx"),131072))){
            if(d.readInt()!=0x53313342)throw new IOException("Unknown particle bank");
            images=new int[limit(d.readInt(),512)];
            for(int i=0;i<images.length;i++){
                int w=limit(d.readInt(),4096),h=limit(d.readInt(),4096);
                ByteBuffer b=bytes(d,w*h*4);
                try{
                    images[i]=RelayGPU.texture(true);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_REPEAT);
                    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_REPEAT);
                    glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,w,h,0,GL_RGBA,GL_UNSIGNED_BYTE,b);
                    glGenerateMipmap(GL_TEXTURE_2D);
                }finally{MemoryUtil.memFree(b);}
            }
            size=new int[limit(d.readInt(),256)];first=new int[size.length];
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            for(int i=0;i<size.length;i++){
                first[i]=data.size()/24;size[i]=limit(d.readInt(),500000);
                data.write(d.readNBytes(size[i]*24));
                if(data.size()!=(first[i]+size[i])*24)throw new EOFException();
            }
            ByteBuffer b=MemoryUtil.memAlloc(data.size()).put(data.toByteArray()).flip();
            try{glBufferData(GL_ARRAY_BUFFER,b,GL_STATIC_DRAW);}finally{MemoryUtil.memFree(b);}
            int count=limit(d.readInt(),2048);
            for(int i=0;i<count;i++)systems.computeIfAbsent(d.readUTF(),s->new ArrayList<>()).add(new Emitter(d));
            for(Emitter e:systems.get("W_Shields"))
                if(e.name.equals("surfaceShineFlow")&&e.mult>=0)shieldScan=images[e.mult];
            if(d.read()!=-1)throw new IOException("Extra bytes in VFX bank");
            LogUtils.getLogger().info("Relay VFX loaded {} systems, {} emitters, {} meshes, {} maps",systems.size(),count,size.length-1,images.length);
        }
    }
    private int uniform(String s)throws IOException{
        int loc=glGetUniformLocation(program,s);
        if(loc==-1)throw new IOException("Missing VFX uniform "+s);
        return loc;
    }
    static Matrix4f viewProjection(RenderLevelStageEvent e){
        return new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(WhipWorldRenderSpace.pose(e).last().pose());
    }
    static void prepare(){
        if(bank!=null||failed)return;
        try(var state=new RelayGPU.State()){
            bank=new RelayVfx();
        }catch(Exception ex){
            failed=true;
            LogUtils.getLogger().error("Relay VFX initialization",ex);
        }
    }

    static void edgeLight(int shader,String effect,float age){
        int loc=glGetUniformLocation(shader,"edgeLight[0]");
        int n=0;
        if(bank!=null&&!failed&&effect!=null){
            for(Emitter em:bank.systems.get(effect)){
                if(em.type!=5||n>=2)continue;
                Particle v=em.traces[0];
                if(age<v.at||age>=v.at+v.life)continue;
                v.sample(age,bank.key);
                float a=bank.key[13]*em.traces.length;
                float[] p=em.params;
                glUniform4f(loc+n++,p[16]*a,p[17]*a,p[18]*a,p[19]);
            }
        }
        while(n<2)glUniform4f(loc+n++,0,0,0,0);
    }
    static boolean render(RenderLevelStageEvent e){
        if(failed)return false;
        try(var state=new RelayGPU.State()){
            if(bank==null)bank=new RelayVfx();
            for(int i=0;i<2;i++){
                glActiveTexture(GL_TEXTURE2+i);
                bank.extras[i]=glGetInteger(GL_TEXTURE_BINDING_2D);
            }
            try{
                bank.start(e);
                bank.events();
            }finally{
                for(int i=0;i<2;i++)RelayGPU.bind(2+i,bank.extras[i]);
            }
            return true;
        }catch(Exception ex){
            failed=true;
            LogUtils.getLogger().error("Relay VFX unavailable",ex);
            return false;
        }
    }
    private void start(RenderLevelStageEvent e){
        camera=e.getCamera();eye=camera.getPosition();partial=e.getPartialTick();
        glBindVertexArray(vao);glUseProgram(program);
        glDisable(GL_CULL_FACE);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDepthMask(false);
        glBlendEquation(GL_FUNC_ADD);glEnable(GL_BLEND);
        Matrix4f vp=viewProjection(e);
        glUniformMatrix4fv(view,false,vp.get(matrix));
        copied=false;canCopy=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)==Minecraft.getInstance().getMainRenderTarget().frameBufferId;
    }
    private void snapshot(){
        if(copied)return;
        var target=Minecraft.getInstance().getMainRenderTarget();
        int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        glBindFramebuffer(GL_READ_FRAMEBUFFER,target.frameBufferId);
        RelayGPU.bind(3,scene);
        if(sceneW!=target.width||sceneH!=target.height){
            sceneW=target.width;sceneH=target.height;
            glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,sceneW,sceneH,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
        }
        glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,sceneW,sceneH);
        glBindFramebuffer(GL_READ_FRAMEBUFFER,read);
        copied=true;
    }
    private void material(Emitter em,boolean heal){
        float[] p=em.params;
        if(p[14]>0)snapshot();
        RelayGPU.bind(0,images[em.base]);
        if(em.mult>=0)RelayGPU.bind(1,images[em.mult]);
        if(em.mask>=0)RelayGPU.bind(2,images[em.mask]);
        glUniform4f(tiles,p[0],p[1],p[2],p[3]);glUniform4f(atlas,p[4],p[5],p[6],p[7]);
        glUniform4f(channel,p[8],p[9],p[10],p[11]);glUniform4f(edge,p[12],p[13],p[14],p[15]);
        glUniform4f(reflection,p[16],p[17],p[18],p[19]);
        glUniform4i(opt,em.flags|(heal?16:0),em.mult+1,em.mask+1,em.blend==3?1:em.blend==2?3:em.type==4&&em.name.startsWith("Edge")?2:0);
        glBindVertexArray(em.type==4?bodyArray:vao);
        glDepthMask(em.blend==3);
        glBlendFuncSeparate(em.blend==2?GL_ZERO:GL_SRC_ALPHA,em.blend==2?GL_ONE_MINUS_SRC_COLOR:em.blend==4||em.blend==0?GL_ONE:GL_ONE_MINUS_SRC_ALPHA,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
    }
    private void flush(Emitter e){
        int n=batch.position()/24;
        if(n==0)return;
        glUniform4fv(inst,batch.flip());
        glDrawArraysInstanced(GL_TRIANGLES,e.type==4?0:first[e.mesh],e.type==4?bodyCount:size[e.mesh],n);
        batch.clear();
    }
    private Matrix4f anchor(Matrix4f m,Vec3 pos){
        return m.translation((float)(pos.x-eye.x),(float)(pos.y-eye.y),(float)(pos.z-eye.z));
    }
    private void beam(Vec3 from,float width){
        Vec3 d=beamEnd.subtract(from);
        Vec3 mid=from.lerp(beamEnd,.5);
        Vec3 cross=d.cross(eye.subtract(mid)).normalize().scale(width);
        anchor(mat,mid).m00((float)cross.x).m01((float)cross.y).m02((float)cross.z)
                .m10((float)d.x*.5f).m11((float)d.y*.5f).m12((float)d.z*.5f);
    }
    private void fx(String system,double time,Vec3 at,Vec3 dir,float scale,float opacity){
        float units=scale*SIZE;
        draw(system,time,at,dir,units,units,units,opacity);
    }
    private void draw(String system,double time,Vec3 at,Vec3 dir,float sx,float sy,float sz,float opacity){
        anchor(root,at).rotateY((float)atan2(dir.x,dir.z));
        if(system.startsWith("BA_tar")||system.startsWith("Q_Mace")||system.startsWith("Q_Hit")||system.equals("R_Mace_Head"))
            root.rotateX((float)-atan2(dir.y,dir.horizontalDistance()));
        root.scale(sx,sy,sz);
        int type=splitGround(system)?AIR:ALL;
        emit(system,time,at,sx,sy,opacity,type);
    }
    private static final int ALL=0,DECAL=1,ARC=2,SURFACE=3,AIR=4,BURST=5;

    private void arc(String system,double time,Entity player,Vec3 dir,float sx,float sy,float sz,float heading,int pass){
        Vec3 pivot=player.getEyePosition(partial).add(0,-.32,0);
        anchor(root,pivot).rotateY((float)atan2(dir.x,dir.z)).rotateX((float)-atan2(dir.y,dir.horizontalDistance()))
            .translate(0,-1.30f,0).rotateY(heading).scale(sx,sy,sz);
        emit(system,time,pivot,sx,sy,1,pass);
    }

    private void imprint(String system,double time,Vec3 hit,Vec3 delta,Direction face,Vec3 aim){
        Vec3 normal=Vec3.atLowerCornerOf(face.getNormal());
        var mark=RelayPlunge.mark(delta,normal,aim);
        boolean flat=RelaySurface.fits(hit,mark);
        if(!flat&&system.startsWith("Q_IndicatorTrap"))return;
        Vec3 base=mark.origin(hit,.028);
        float sx=(float)(mark.halfWidth()/200.),sy=.0077f*SIZE;
        RelayStamp.transform(root,mark,base.subtract(eye),sy);
        emit(system,time,base,sx,sy,system.startsWith("Q_IndicatorTrap")?1.32f:1,flat?DECAL:BURST);
    }
    private void emit(String system,double time,Vec3 at,float sx,float sy,float opacity,int pass){
        if(time<0||opacity<=0)return;
        List<Emitter> list=systems.get(system);
        if(list==null)return;
        boolean heal=system.equals("W_Shield_Consume");
        boolean persistent=system.contains("_Aura_")||system.startsWith("R_Spirit");

        for(Emitter em:list){
            if(pass==AIR||pass==SURFACE){
                boolean floor=heal?(em.flags&4)!=0:em.name.equals("ClockBase")||em.name.equals("Underlit")||em.name.equals("ground")
                        ||em.name.equals("afterGlow")||em.name.startsWith("Ring_");
                if(floor!=(pass==SURFACE))continue;
            }

            if(pass==BURST&&(em.type!=0||em.name.startsWith("CameraFacingFlash")))continue;
            if(pass==ARC&&em.type!=2||pass==DECAL&&em.type==2)continue;

            if(system.contains("_Aura_")&&(em.name.equals("Underlit")||em.name.equals("OverGlow")))continue;

            if(em.name.equals("LightRadius")&&system.equals("R_Victim_Aura_Morde"))continue;
            if(em.type==5||em.type==4&&bodyCount==0||em.params[14]>0&&!canCopy)continue;

            boolean loop=persistent&&(em.maxLife>=5||em.traces[em.traces.length-1].at>4);
            float sec=(float)(loop&&time>=6?3+(time-3)%3:time);

            if(pass==DECAL&&system.startsWith("Q_Impact")){
                if(time>=.90)continue;
                if(em.type==1&&em.lastEmission>=.30f&&sec>.12f){
                    sec=.12f+(sec-.12f)*(em.lastEmission-.12f)/.78f;
                }else if(em.lastEmission>.90f&&sec>.15f){
                    sec=.15f+(sec-.15f)*(em.lastEmission-.15f)/.75f;
                }
            }
            boolean ready=false;
            for(int i=em.begin(sec);i<em.traces.length;i++){
                Particle v=em.traces[i];
                if(v.at>sec)break;
                if(v.at+v.life<=sec)continue;
                v.sample(sec,key);
                if(loop&&time>6&&v.life>=5){

                    for(int c=14;c<=17;c++){
                        double speed=(v.keys[v.keys.length-STRIDE+c]-v.keys[c])/v.life;
                        key[c]+=(float)((time-sec)*speed%1.);
                    }
                }
                if(key[13]<.001f)continue;
                if(!ready){batch.clear();material(em,heal);ready=true;}
                float a=opacity;
                if(em.type==4){
                    mat.set(body);
                    a*=em.traces.length>1?.12f:.74f;
                }else if(em.type==3){
                    beam(at,sx*key[7]);
                }else{
                    mat.set(root).translate(key[1],key[2],key[3]);
                    if(pass==DECAL&&em.type==0&&em.name.startsWith("CameraFacingFlash")){

                        mat.rotateX((float)(PI/2)).scale(key[7]*.51f,key[8]*.76f,1);
                    }else if(heal&&em.type==0&&pass==SURFACE){

                        mat.m31(root.m31()+.006f).rotateX((float)(-PI/2)).rotateZ(key[6]).scale(key[7],key[8],1);
                    }else if(em.type==0){
                        if(heal){
                            float depth=(mat.m30()*camera.getLookVector().x()+mat.m31()*camera.getLookVector().y()+mat.m32()*camera.getLookVector().z());
                            a*=(float)RelayMotion.ease((depth-.12)/.75);
                            if(a<.002f)continue;
                        }
                        mat.translation(mat.m30(),mat.m31(),mat.m32());
                        if((em.flags&8)!=0)mat.rotateY((float)atan2(-mat.m30(),-mat.m32()));
                        else mat.rotate(camera.rotation());
                        mat.rotateZ(sx<0?-key[6]:key[6]).scale(sx*key[7],sy*key[8],1);
                    }else{
                        if(pass==DECAL&&em.type==1&&em.name.startsWith("Temp_GroundGlow")){

                            mat.rotateX((float)(PI/2)).scale(-key[7],-key[8],1);
                        }else if(pass==DECAL&&em.type==1&&(em.name.startsWith("HITBOX")||em.name.startsWith("SpikeGroundLine")
                            ||em.name.startsWith("IND_PART")||em.name.startsWith("UP_")||em.name.equals("firewaves")||em.name.equals("ClickFlash"))){

                            float width=key[8],length=key[7];
                            if(em.name.equals("IND_PART_4_L")){width*=90f/85;length*=90f/85;}
                            mat.rotateX((float)(PI/2)).scale(-width,length,1);
                        }else mat.rotateYXZ(key[5],key[4],key[6]).scale(key[7],key[8],key[9]);
                    }
                }
                batch.put(mat.m00()).put(mat.m10()).put(mat.m20()).put(mat.m30());
                batch.put(mat.m01()).put(mat.m11()).put(mat.m21()).put(mat.m31());
                batch.put(mat.m02()).put(mat.m12()).put(mat.m22()).put(mat.m32());
                batch.put(key[10]).put(key[11]).put(key[12]).put(key[13]*a).put(key,14,6);
                batch.put(em.params[20]*(sec-v.at)).put(em.type==3?(float)at.distanceTo(beamEnd)/(em.params[21]*sx):0);
                if(!batch.hasRemaining())flush(em);
            }
            if(ready)flush(em);
        }
    }
    void upload(float[] points,float[] uv,int[] indices){
        int bytes=indices.length*24;
        if(skinBuffer==null||skinBuffer.capacity()<bytes)skinBuffer=org.lwjgl.BufferUtils.createByteBuffer(bytes);
        skinBuffer.clear();
        for(int i:indices)skinBuffer.putFloat(points[i*3]).putFloat(points[i*3+1]).putFloat(points[i*3+2])
            .putFloat(uv[2*i]).putFloat(uv[2*i+1]).putInt(-1);
        glBindBuffer(GL_ARRAY_BUFFER,bodyBuffer);
        glBufferData(GL_ARRAY_BUFFER,skinBuffer.flip(),GL_STREAM_DRAW);
        bodyCount=indices.length;
    }
    private Vec3 feet(Entity e){return e.getPosition(partial).add(0,.035,0);}
    private boolean local(Entity e){return e==Minecraft.getInstance().player&&Minecraft.getInstance().options.getCameraType().isFirstPerson();}
    private Vec3 center(Entity e){return e.getPosition(partial).add(0,e.getBbHeight()*.55,0);}
    private void barrier(Frame f,double now){
        Entity owner=RelayClient.world.getEntity(f.owner());
        if(!(owner instanceof LivingEntity p)||RelayClient.hidden(p)||p.distanceToSqr(eye)>2401)return;
        Vec3 dir=p.getViewVector(partial);
        double age=now-f.start();
        boolean inside=local(p);
        bodyCount=0;
        var assets=RelayEffects.get();
        if(!inside&&assets!=null){
            anchor(body,p.getPosition(partial)).rotateY((float)toRadians(-p.getViewYRot(partial)))
                .scale(1.39f,.92f,1.46f).translate(0,-.14f,0);
            assets.surface(this,RelayClient.duel(p)==null?0:1,p,partial,now,age);
        }
        fx("W_Shield_ignition",age*.05,feet(p),dir,.0064f,inside?.45f:1);
        fx("W_Shields",age*.05,center(p),dir,.0066f,inside?.14f:1);
    }
    private static boolean splitGround(String system){
        return system.equals("W_Shield_Consume")||system.startsWith("R_Spirit")||system.equals("R_Form_Swap_1")||system.equals("R_Cast");
    }

    private void groundFx(String system,double time,Entity actor,Vec3 dir,float scale,float opacity){
        boolean separated=splitGround(system);
        if(system.equals("W_Shield_Consume")){
            if(time>2.7)return;

            if(time>1.5){fx(system,time,feet(actor),dir,scale,opacity);return;}
        }else if(time>1.6&&!system.startsWith("R_Spirit"))return;
        if(separated)fx(system,time,feet(actor),dir,scale,opacity);
        Vec3 pos=actor.getPosition(partial);
        var hit=actor.level().clip(new ClipContext(pos.add(0,.22,0),pos.add(0,-7,0),
            ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,actor));
        if(hit.getType()!=HitResult.Type.BLOCK||hit.getDirection()!=Direction.UP)return;
        double h=max(0,pos.y-hit.getLocation().y);
        float units=scale*SIZE;
        Vec3 base=hit.getLocation().add(0,.016,0);
        anchor(root,base).rotateY((float)atan2(dir.x,dir.z)).scale(units);
        emit(system,time,base,units,units,opacity*(float)(1-RelayMotion.ease(h/6)),separated?SURFACE:ALL);
    }
    private void realm(Frame f,double now){
        double age=(now-f.start())*.05;
        Entity p=RelayClient.world.getEntity(f.owner()),target=RelayClient.world.getEntity(f.target());
        if(p!=null){
            groundFx("R_Morde_Enter",age,p,FORWARD,.008f,local(p)?.34f:1);
            groundFx("R_Form_Swap_1",age,p,p.getViewVector(partial),.007f,local(p)?.52f:1);
            if(age<.15)fx("R_Morde_Aura_Self",age,feet(p),FORWARD,.007f,local(p)?.4f:1);
        }
        if(target!=null){
            groundFx("R_Victim_Enter",age,target,FORWARD,.008f,local(target)?.34f:1);
        }
    }
    private void plunge(RelayClient.State state,double now){
        Frame f=state.stroke;
        if(f.at().distanceToSqr(eye)>3600)return;
        Entity p=Minecraft.getInstance().level.getEntity(f.owner());
        if(p==null||RelayClient.hidden(p))return;
        double age=now-f.start(),t=age*.05;
        Vec3 dir=f.target()==-2?RelayPlunge.groundAim(p,f.dir()):f.dir();
        String suffix=f.value()==1?"_Ultimate":"";
        String indicator="Q_IndicatorTrap"+suffix;
        var contact=state.contact;
        double reach=contact==null?RelayRules.Q_REACH:contact.dir().length();
        var land=state.preview(p,dir,now);
        if(land!=null){
            Vec3 path=land.getLocation().subtract(RelayPlunge.pivot(p));
            reach=path.length();

            imprint(indicator,min(.40,max(.035,t)),land.getLocation(),path,land.getDirection(),dir);
        }

        float lengthScale=(float)min(.00833333*SIZE,max(.001,(reach-.08)/675));
        if(age>=8&&age<=18)arc(indicator,t,p,dir,(float)(RelayRules.Q_HALF_WIDTH/105.),.0077f*SIZE,lengthScale,0,ARC);
        if(age<16){
            var motion=RelayMotion.plunge(RelayMotion.clock(age,f.duration(),true),p instanceof LivingEntity l&&l.getMainArm()==HumanoidArm.LEFT?-1:1,false,f.value()==1,state.stopAngle);
            Vec3 tip=motion.point(p.getEyePosition(partial),dir,4.05);
            if(contact!=null&&age<14)tip=contact.at();
            fx("Q_Mace_Charge"+suffix,t,tip,dir,.0055f,1);
        }
    }
    private void events(){
        var mc=Minecraft.getInstance();
        double now=RelayClient.now(partial);
        var duel=RelayClient.duel(mc.player);
        for(var s:RelayClient.actors.values()){
            if(s.inside(now)&&duel==s)realm(s.realm,now);
            if(s.barrier!=null)barrier(s.barrier,now);
            if(s.plunging(now))plunge(s,now);
        }
        for(Frame f:RelayClient.sparks){
            double age=now-f.start(),t=age*.05;
            if(age<0||f.at().distanceToSqr(eye)>3600||f.action()==BARRIER)continue;
            Entity p=mc.level.getEntity(f.owner()),target=f.target()<0?null:mc.level.getEntity(f.target());
            if(p==null||RelayClient.hidden(p))continue;
            Vec3 dir=f.dir(),base=feet(p);
            boolean first=local(p);
            switch(f.action()){
                case SWING,BACK -> {
                    boolean rev=f.action()==BACK;

                    if(p instanceof LivingEntity l&&l.getMainArm()==HumanoidArm.LEFT)rev=!rev;
                    double time=RelayMotion.clock(age,f.duration(),false)-.60+.14;
                    dir=RelayPlunge.view(p,partial);
                    arc("AutoAttack_R2L_A",time,p,dir,(rev?.015f:-.015f)*SIZE,.006f*SIZE,.015f*SIZE,
                        (float)-PI,ALL);
                }
                case SLAM -> {
                    if(age>=f.duration())continue;
                    String variant=abs(f.value())<.9?"_Miss":abs(f.value())>1.1?"_Mega":"";

                    Direction face=f.target()<=-2?Direction.from3DDataValue(-2-f.target()):Direction.UP;
                    var actor=RelayClient.of(p);
                    Vec3 aim=actor!=null&&actor.stroke!=null?actor.stroke.dir():dir;
                    imprint("Q_Impact"+variant+(f.value()<0?"_Ultimate":""),t,f.at(),dir,face,aim);
                }
                case HIT -> {
                    boolean reverse=(f.duration()==11)^(p instanceof LivingEntity l&&l.getMainArm()==HumanoidArm.LEFT);
                    String name=abs(f.value())>=1.9?"Q_Hit_Empowered":abs(f.value())>1.1?"Q_Hit":"BA_tar_R2L";
                    float units=.007f*SIZE;
                    draw(name,t,f.at(),dir,!reverse&&f.duration()!=15?-units:units,units,units,1);
                }
                case PARRY,HEAL,BREAK -> {
                    bodyCount=0;
                    var assets=RelayEffects.get();
                    if(!first&&assets!=null&&age<f.duration()&&p instanceof LivingEntity living){
                        int mode=RelayClient.duel(p)==null?0:1;
                        anchor(body,p.getPosition(partial)).rotateY((float)toRadians(-p.getViewYRot(partial)))
                            .scale(1.39f,.92f,1.46f).translate(0,-.14f,0);
                        if(f.action()==PARRY)assets.surface(this,mode,living,partial,now,age);
                        else assets.exitSurface(this,mode,f,age/f.duration());
                    }
                    if(f.action()==PARRY)fx("W_Shield_ignition",t,base,dir,.0053f,.63f);
                    else if(f.action()==HEAL)groundFx("W_Shield_Consume",t,p,dir,.0064f,first?.61f:1);
                    else fx("W_Shield_Fail",t,base,dir,.0064f,first?.61f:1);
                }
                case MARK -> {
                    if(target==null)continue;
                    beamEnd=center(target);
                    groundFx("R_Cast",t,target,dir,.007f,1);
                    double reach=RelayMotion.cast(t*20,1,false,false).castReach;
                    int side=p instanceof LivingEntity a&&a.getMainArm()==HumanoidArm.LEFT?-1:1;
                    Vec3 hand=center(p).add(0,.21+.235*reach,0).add(dir.scale(.34+.4*reach))
                        .add(dir.cross(new Vec3(0,1,0)).normalize().scale(side*(.31-.19*reach)));
                    fx("R_Cast_Beam",t,hand,dir,.0065f,1);
                    Vec3 tip=RelayMotion.cast(age,p instanceof LivingEntity l&&l.getMainArm()==HumanoidArm.LEFT?-1:1,false,false)
                        .point(p.getEyePosition(partial),dir,4.05);
                    fx("R_Mace_Head",t,tip,dir,.004f,first?.43f:1);
                }
                case EXIT,DOWN -> {
                    groundFx("R_Morde_Exit",t,p,dir,.008f,1);
                    if(target!=null)groundFx("R_Victim_Exit",t,target,dir,.008f,1);
                }
            }
        }
    }
}
