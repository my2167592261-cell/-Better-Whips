package com.betterwhips.client;

import com.betterwhips.relay.RelayItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.*;
import static org.lwjgl.opengl.GL32C.*;

public final class RelayRedLight {
    private static final float[] matrix=new float[16],lights=new float[32];
    private static int program,vao,depth,w,h,ttl,inverse,count,lamps;
    private static boolean failed;
    private static void render(int n){
        glUniform4fv(lamps,lights);
        glUniform1i(count,n);
        glDrawArrays(GL_TRIANGLES,0,3);
    }
    @SubscribeEvent(priority=EventPriority.LOW)
    public static void draw(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||failed||ShaderCompat.isIrisShadowPass())return;
        if(ShaderCompat.isShaderPackInUse()){
            if(depth!=0&&--ttl==0){glDeleteTextures(depth);depth=w=h=0;}
            return;
        }
        drawLight(e);
    }
    static void drawLight(RenderLevelStageEvent e){
        if(failed)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.level!=RelayClient.world||mc.player==null)return;
        if(!ShaderCompat.isShaderPackInUse()&&depth!=0&&--ttl==0){glDeleteTextures(depth);depth=w=h=0;}
        double now=RelayClient.now(e.getPartialTick());
        var eye=e.getCamera().getPosition();
        int n=0;
        RelayGPU.State saved=null;
        int read=0;
        try{
            for(var s:RelayClient.actors.values()){
                var f=s.darkness;
                if(f==null)continue;
                var actor=mc.level.getEntity(f.owner());
                if(!(actor instanceof Player p)||!RelayItem.held(p)||!p.isAlive()||RelayClient.hidden(p)||p.distanceToSqr(eye)>2304)continue;
                double age=now-s.darknessStart;
                double gain=Math.min(1,age/3)*Math.min(1,(f.start()+f.duration()-now)/7);
                if(gain<=0)continue;
                if(saved==null){
                    var target=mc.getMainRenderTarget();
                    if(!target.useDepth||glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId)return;
                    read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
                    saved=new RelayGPU.State();
                    if(saved.viewport[2]!=target.width||saved.viewport[3]!=target.height)return;
                    if(program==0){
                        program=RelayGPU.program("quad.vert","darkness.frag");
                        vao=glGenVertexArrays();
                        inverse=glGetUniformLocation(program,"inverseVP");
                        count=glGetUniformLocation(program,"count");
                        lamps=glGetUniformLocation(program,"lamps[0]");
                    }
                    if(depth==0)depth=RelayGPU.texture(false);
                    RelayGPU.bind(0,depth);ttl=180;
                    if(w!=target.width||h!=target.height){
                        w=target.width;h=target.height;
                        glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT24,w,h,0,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,0L);
                    }
                    glBindFramebuffer(GL_READ_FRAMEBUFFER,target.frameBufferId);
                    glCopyTexSubImage2D(GL_TEXTURE_2D,0,0,0,0,0,w,h);
                    glUseProgram(program);glBindVertexArray(vao);
                    glUniformMatrix4fv(inverse,false,RelayVfx.viewProjection(e).invert().get(matrix));
                    glDisable(GL_CULL_FACE);glDisable(GL_DEPTH_TEST);glDepthMask(false);
                    glEnable(GL_BLEND);glBlendEquation(GL_FUNC_ADD);glBlendFuncSeparate(GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
                }
                var center=p.getPosition(e.getPartialTick()).add(0,p.getBbHeight()*.47,0).subtract(eye);
                lights[n*4]=(float)center.x;lights[n*4+1]=(float)center.y;lights[n*4+2]=(float)center.z;
                lights[n*4+3]=(float)(gain*(1+.09*Math.sin(age*.34)+.4*Math.exp(-age*.21)));
                if(++n==8){render(n);n=0;}
            }
            if(n>0)render(n);
        }catch(Exception ex){
            failed=true;com.mojang.logging.LogUtils.getLogger().warn("Relay lighting unavailable",ex);
        }finally{
            if(saved!=null){glBindFramebuffer(GL_READ_FRAMEBUFFER,read);saved.close();}
        }
    }
}
