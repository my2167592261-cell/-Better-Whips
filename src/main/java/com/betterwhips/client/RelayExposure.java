package com.betterwhips.client;

import com.betterwhips.relay.RelayNet.Frame;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import static com.betterwhips.relay.RelayMotion.ease;
import static com.betterwhips.relay.RelayNet.*;
import static org.lwjgl.opengl.GL32C.*;

public final class RelayExposure {
    private static Frame outgoing;
    private static int action=-1,program,vao,amount;
    private static double start;
    private static boolean failed;

    static void reset(){action=-1;outgoing=null;}
    static void event(Frame f,RelayClient.State state){
        var player=Minecraft.getInstance().player;
        if(player==null)return;
        double now=RelayClient.now(Minecraft.getInstance().getFrameTime());
        if(f.owner()!=player.getId()&&f.target()!=player.getId())return;
        if(f.action()==MARK||f.action()==ENTER){
            reset();return;
        }
        if((f.action()==DOWN||f.action()==EXIT)&&state.realm!=null){
            outgoing=state.realm;action=f.action();start=now;
        }
    }
    static double exposure(double now){
        double t=Math.max(0,now-start);
        return action<0?0:ease(t/5)*(1-ease((t-5)/10));
    }
    static Frame outgoing(double now){
        if(outgoing!=null&&now-start>=8)outgoing=null;
        return outgoing;
    }
    static float remaining(double now){
        return (float)(1-ease((now-start-2)/6));
    }

    public static void render(float partial){
        if(failed||action<0||Minecraft.getInstance().level!=RelayClient.world||ShaderCompat.isIrisShadowPass())return;
        double now=RelayClient.now(partial);
        if(now-start>18){reset();return;}
        double value=exposure(now);
        if(value<.0001)return;
        try(var old=new RelayGPU.State()){
            if(old.target!=Minecraft.getInstance().getMainRenderTarget().frameBufferId)return;
            if(program==0){
                program=RelayGPU.program("quad.vert","exposure.frag");
                amount=glGetUniformLocation(program,"amount");
                vao=glGenVertexArrays();
            }
            glDisable(GL_SCISSOR_TEST);glDisable(GL_CULL_FACE);glDisable(GL_DEPTH_TEST);glDepthMask(false);
            glEnable(GL_BLEND);glBlendEquation(GL_FUNC_ADD);
            glBlendFuncSeparate(GL_ZERO,GL_SRC_COLOR,GL_ZERO,GL_ONE);
            glUseProgram(program);glBindVertexArray(vao);
            glUniform1f(amount,(float)value);
            glDrawArrays(GL_TRIANGLES,0,3);
        }catch(Exception err){
            failed=true;
            LogUtils.getLogger().warn("Cannot apply realm transition",err);
        }
    }
}
