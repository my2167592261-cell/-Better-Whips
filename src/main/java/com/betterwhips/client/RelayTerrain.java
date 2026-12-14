package com.betterwhips.client;

import com.betterwhips.relay.RelayRules;
import com.betterwhips.config.WhipShadowConfig;
import com.betterwhips.config.WhipShadowConfig.Reflection;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent.Stage;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import com.mojang.logging.LogUtils;
import org.joml.Matrix4f;
import static org.lwjgl.opengl.GL32C.*;

public final class RelayTerrain {
    private static int program,vao,rgb,depth,actors,front,width,height,source,remaining;
    private static int reflect,frame,rw,rh;
    private static boolean disabled,valid,baseline;
    private static final float[] matrix=new float[16];

    public static boolean replacesSky(){
        return valid&&!disabled&&RelayClient.duel(Minecraft.getInstance().player)!=null
                &&!ShaderCompat.isShaderPackInUse()&&!ShaderCompat.isIrisShadowPass();
    }
    private static void allocate(int texture,int format,int w,int h){
        glBindTexture(GL_TEXTURE_2D,texture);
        glTexImage2D(GL_TEXTURE_2D,0,format,w,h,0,format==GL_RGBA8?GL_RGBA:GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,0L);
    }
    private static void copy(int tex,int unit){
        RelayGPU.bind(unit,tex);
        glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,width,height);
    }
    private static void discardReflection(){
        if(frame!=0){glDeleteFramebuffers(frame);glDeleteTextures(reflect);}
        frame=reflect=rw=rh=0;
    }
    private static void release(){
        discardReflection();
        glDeleteTextures(rgb);glDeleteTextures(depth);glDeleteTextures(front);glDeleteTextures(actors);
        glDeleteVertexArrays(vao);glDeleteProgram(program);
        program=vao=width=height=rgb=depth=actors=front=0;
    }
    private static int loc(String key){return glGetUniformLocation(program,key);}
    private static void init(int w,int h)throws Exception{
        if(program==0){
            program=RelayGPU.program("quad.vert","realm.frag");
            vao=glGenVertexArrays();
            rgb=RelayGPU.texture(false);depth=RelayGPU.texture(false);
            actors=RelayGPU.texture(false);front=RelayGPU.texture(false);
            glUseProgram(program);
            glUniform1i(loc("terrain"),0);glUniform1i(loc("solidZ"),1);
            glUniform1i(loc("sceneZ"),2);glUniform1i(loc("finalZ"),3);
            glUniform1i(loc("mirror"),4);glUniform1i(loc("alphabet"),5);
        }
        if(width!=w||height!=h){
            width=w;height=h;
            glActiveTexture(GL_TEXTURE0);
            allocate(rgb,GL_RGBA8,w,h);
            allocate(depth,GL_DEPTH_COMPONENT24,w,h);
            allocate(actors,GL_DEPTH_COMPONENT24,w,h);
            allocate(front,GL_DEPTH_COMPONENT24,w,h);
        }
    }
    private static void draw(int pass){
        glUniform1i(loc("layer"),pass);
        glDrawArrays(GL_TRIANGLES,0,3);
    }
    private static boolean reflect(Reflection quality,RelayGPU.State old){
        int scale=quality==Reflection.LOW?2:1;
        int w=Math.max(1,width/scale),h=Math.max(1,height/scale);
        glBindTexture(GL_TEXTURE_2D,0);
        if(w!=rw||h!=rh){
            discardReflection();
            rw=w;rh=h;
            frame=glGenFramebuffers();reflect=RelayGPU.texture(false);

            RelayGPU.bind(0,rgb);
            RelayGPU.bind(4,reflect);
            allocate(reflect,GL_RGBA8,w,h);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glBindTexture(GL_TEXTURE_2D,0);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,frame);
            glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,reflect,0);
            if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE){
                old.target();discardReflection();return false;
            }
        }else glBindFramebuffer(GL_DRAW_FRAMEBUFFER,frame);
        glViewport(0,0,w,h);
        glUniform1i(loc("steps"),quality==Reflection.LOW?10:22);
        draw(2);
        old.target();RelayGPU.bind(4,reflect);
        return true;
    }
    private static void light(String name,int id,RenderLevelStageEvent e){
        var actor=RelayClient.world.getEntity(id);
        if(actor==null){glUniform4f(loc(name),0,0,0,0);return;}
        var center=actor.getPosition(e.getPartialTick()).add(0,actor.getBbHeight()*.47,0);
        var offset=center.subtract(e.getCamera().getPosition());
        float scale=RelayRules.lampScale(actor.getBbWidth(),actor.getBbHeight());
        glUniform4f(loc(name),(float)offset.x,(float)offset.y,(float)offset.z,scale);
    }
    @SubscribeEvent public static void stage(RenderLevelStageEvent e){
        Stage s=e.getStage();
        boolean first=s==Stage.AFTER_CUTOUT_BLOCKS,middle=s==Stage.AFTER_BLOCK_ENTITIES,last=s==Stage.AFTER_TRANSLUCENT_BLOCKS;
        if(disabled||(!first&&!middle&&!last))return;
        if(first){valid=false;baseline=false;}
        if(!first&&!valid)return;
        var mc=Minecraft.getInstance();
        var encounter=RelayClient.duel(mc.player);
        double current=RelayClient.now(e.getPartialTick());
        var realm=encounter==null?RelayExposure.outgoing(current):encounter.realm;
        if(realm==null){
            if(first&&program!=0&&--remaining<=0)release();
            return;
        }
        if(ShaderCompat.isIrisShadowPass()||ShaderCompat.isShaderPackInUse())return;
        double age=current-realm.start();
        if(age<=0)return;
        var target=mc.getMainRenderTarget();
        if(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId||!target.useDepth)return;
        int letters=RelayGlyphs.texture();
        int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
        try(var old=new RelayGPU.State()){
            int w=old.viewport[2],h=old.viewport[3];
            if(w!=target.width||h!=target.height||w<=0||h<=0||old.viewport[0]!=0||old.viewport[1]!=0)return;
            glBindFramebuffer(GL_READ_FRAMEBUFFER,target.frameBufferId);
            if(first){
                init(w,h);remaining=180;source=target.frameBufferId;valid=true;
            }else if(w!=width||h!=height||source!=target.frameBufferId)return;
            if(middle){
                copy(actors,1);baseline=true;return;
            }
            if(last&&!baseline)return;
            glActiveTexture(GL_TEXTURE2);int p2=glGetInteger(GL_TEXTURE_BINDING_2D);
            glActiveTexture(GL_TEXTURE3);int p3=glGetInteger(GL_TEXTURE_BINDING_2D);
            glActiveTexture(GL_TEXTURE4);int p4=glGetInteger(GL_TEXTURE_BINDING_2D);
            glActiveTexture(GL_TEXTURE5);int p5=glGetInteger(GL_TEXTURE_BINDING_2D);
            try{
                RelayGPU.bind(5,letters);
                copy(rgb,0);
                if(first)copy(depth,1);else RelayGPU.bind(1,depth);
                RelayGPU.bind(2,first?depth:actors);
                if(last)copy(front,3);else RelayGPU.bind(3,depth);
                RelayGPU.bind(4,0);
                glBindVertexArray(vao);glUseProgram(program);
                var rel=e.getCamera().getPosition().subtract(realm.at());
                glUniform4f(loc("arena"),(float)rel.x,(float)rel.y,(float)rel.z,realm.value());
                light("caster",realm.owner(),e);
                light("opponent",realm.target(),e);
                Matrix4f vp=RelayVfx.viewProjection(e);
                glUniformMatrix4fv(loc("vp"),false,vp.get(matrix));
                glUniformMatrix4fv(loc("inverseVP"),false,vp.invert().get(matrix));
                glUniform1f(loc("phase"),(float)Math.min(1,age/9)*(encounter==null?RelayExposure.remaining(current):1));
                glUniform1f(loc("clock"),(float)(age*.05));
                glDisable(GL_SCISSOR_TEST);glDisable(GL_DEPTH_TEST);glDisable(GL_BLEND);
                glDisable(GL_CULL_FACE);glDepthMask(false);
                boolean active=false;
                if(last){
                    Reflection mode=WhipShadowConfig.reflections();
                    if(mode==Reflection.OFF)discardReflection();
                    else active=reflect(mode,old);
                }
                glUniform1i(loc("wet"),active?1:0);
                draw(first?0:1);
            }finally{RelayGPU.bind(2,p2);RelayGPU.bind(3,p3);RelayGPU.bind(4,p4);RelayGPU.bind(5,p5);}
        }catch(Exception ex){
            disabled=true;
            LogUtils.getLogger().warn("Relay environment shading unavailable",ex);
        }finally{glBindFramebuffer(GL_READ_FRAMEBUFFER,read);}
    }
}
