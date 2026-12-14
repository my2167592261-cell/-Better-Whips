package com.betterwhips.client;

import org.joml.Matrix4f;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryStack;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import static org.lwjgl.opengl.GL32C.*;

public final class RelayGPU implements AutoCloseable {
    private final RelayRig rig;
    private int mesh,quad,vao,vbo,ibo,atlas,joints,fbo,color,depth,w,h;
    private final float[] matrix=new float[16];
    private static int shader(String file,int type)throws IOException{
        int id=glCreateShader(type);
        try(InputStream in=RelayRig.asset("relay/"+file)){
            glShaderSource(id,new String(in.readAllBytes(),StandardCharsets.UTF_8));
            glCompileShader(id);
            if(glGetShaderi(id,GL_COMPILE_STATUS)==0)throw new IOException(file+" "+glGetShaderInfoLog(id));
            return id;
        }
    }
    static int program(String v,String f)throws IOException{
        int a=shader(v,GL_VERTEX_SHADER),b=shader(f,GL_FRAGMENT_SHADER),p=glCreateProgram();
        glAttachShader(p,a);glAttachShader(p,b);
        glBindAttribLocation(p,0,"position");glBindAttribLocation(p,1,"tex");glBindAttribLocation(p,2,"skin");
        glLinkProgram(p);glDeleteShader(a);glDeleteShader(b);
        if(glGetProgrami(p,GL_LINK_STATUS)==0)throw new IOException(glGetProgramInfoLog(p));
        return p;
    }
    static void bind(int unit,int id){glActiveTexture(GL_TEXTURE0+unit);glBindTexture(GL_TEXTURE_2D,id);}
    static int texture(boolean linear){
        int t=glGenTextures();bind(0,t);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,linear?GL_LINEAR_MIPMAP_LINEAR:GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,linear?GL_LINEAR:GL_NEAREST);
        return t;
    }
    public RelayGPU(RelayRig rig)throws IOException {
        this.rig=rig;
        try(State old=new State();MemoryStack stack=MemoryStack.stackPush()){
            mesh=program("skin.vert","skin.frag");quad=program("quad.vert","resolve.frag");
            glUseProgram(mesh);glUniform1i(glGetUniformLocation(mesh,"joints"),1);glUniform1i(glGetUniformLocation(mesh,"atlas"),0);
            glUseProgram(quad);glUniform1i(glGetUniformLocation(quad,"screen"),0);glUniform1i(glGetUniformLocation(quad,"depthMap"),1);
            vao=glGenVertexArrays();glBindVertexArray(vao);
            vbo=glGenBuffers();glBindBuffer(GL_ARRAY_BUFFER,vbo);glBufferData(GL_ARRAY_BUFFER,rig.vertices,GL_STATIC_DRAW);
            ibo=glGenBuffers();glBindBuffer(GL_ELEMENT_ARRAY_BUFFER,ibo);glBufferData(GL_ELEMENT_ARRAY_BUFFER,rig.indices,GL_STATIC_DRAW);
            for(int i=0;i<3;i++){glEnableVertexAttribArray(i);glVertexAttribPointer(i,i==1?2:3,GL_FLOAT,false,32,i==0?0L:i==1?12L:20L);}
            joints=texture(false);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA32F,4,rig.count,0,GL_RGBA,GL_FLOAT,0L);
            atlas=texture(true);
            try(var in=RelayRig.asset("textures/relay/armor.png")){
                byte[] bytes=in.readAllBytes();
                var width=stack.mallocInt(1);var height=stack.mallocInt(1);
                ByteBuffer image=STBImage.stbi_load_from_memory(ByteBuffer.allocateDirect(bytes.length).put(bytes).flip(),width,height,stack.mallocInt(1),4);
                if(image==null)throw new IOException(STBImage.stbi_failure_reason());
                try{glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width.get(0),height.get(0),0,GL_RGBA,GL_UNSIGNED_BYTE,image);}
                finally{STBImage.stbi_image_free(image);}
                glGenerateMipmap(GL_TEXTURE_2D);
            }
            fbo=glGenFramebuffers();color=texture(true);depth=texture(false);
        }catch(IOException|RuntimeException ex){close();throw ex;}
    }
    private void target(int width,int height){
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);
        if(w==width&&h==height)return;
        bind(0,color);glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,width,height,0,GL_RGBA,GL_UNSIGNED_BYTE,0L);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
        bind(0,depth);glTexImage2D(GL_TEXTURE_2D,0,GL_DEPTH_COMPONENT24,width,height,0,GL_DEPTH_COMPONENT,GL_UNSIGNED_INT,0L);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth,0);
        if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)throw new IllegalStateException("Relay framebuffer");
        w=width;h=height;
    }

    private void uploadJoints(){

        glTexSubImage2D(GL_TEXTURE_2D,0,0,0,4,rig.count,GL_RGBA,GL_FLOAT,rig.palette);
    }
    public void draw(Matrix4f mvp,int clip,boolean bloom,String effect,float age,float shieldAge,float shieldPower,float consume){
        try(State old=new State()){
            glBindVertexArray(vao);glDisable(GL_CULL_FACE);glDisable(GL_BLEND);glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDepthMask(true);
            if(bloom){
                float ratio=Math.min(1f,1600f/Math.max(old.viewport[2],old.viewport[3]));
                target(Math.max(2,Math.round(old.viewport[2]*ratio)),Math.max(2,Math.round(old.viewport[3]*ratio)));
                glDisable(GL_SCISSOR_TEST);glViewport(0,0,w,h);
                glClearBufferfv(GL_COLOR,0,new float[]{0,0,0,0});glClearBufferfv(GL_DEPTH,0,new float[]{1});
            }
            bind(1,joints);uploadJoints();
            bind(0,atlas);glUseProgram(mesh);glUniformMatrix4fv(glGetUniformLocation(mesh,"mvp"),false,mvp.get(matrix));
            RelayVfx.edgeLight(mesh,effect,age);
            int scan=shieldPower>0?RelayVfx.shieldMap():0;
            if(scan!=0)old.bindScan(scan);
            glUniform1i(glGetUniformLocation(mesh,"scanMap"),2);
            glUniform4f(glGetUniformLocation(mesh,"shield"),shieldAge,shieldPower,consume,scan==0?0:1);
            long offset=0;int elements=0;
            for(int i=0;i<rig.groups.length;i++){
                int g=rig.groups[i],n=rig.counts[i];
                if(clip>=12||g==0||g==(clip>=6?2:1))elements+=n;
                else{
                    if(elements>0)glDrawElements(GL_TRIANGLES,elements,GL_UNSIGNED_INT,offset);
                    offset+=(elements+n)*4L;elements=0;
                }
            }
            if(elements>0)glDrawElements(GL_TRIANGLES,elements,GL_UNSIGNED_INT,offset);
            if(!bloom)return;
            old.target();bind(0,color);glGenerateMipmap(GL_TEXTURE_2D);bind(1,depth);
            glUseProgram(quad);glUniform1f(glGetUniformLocation(quad,"radius"),Math.max(1,(float)(Math.log(Math.min(w,h)/140.)/Math.log(2))));
            glUniform1i(glGetUniformLocation(quad,"halo"),0);glDrawArrays(GL_TRIANGLES,0,3);
            glDepthMask(false);glEnable(GL_BLEND);glBlendEquation(GL_FUNC_ADD);glBlendFuncSeparate(GL_ONE,GL_ONE,GL_ZERO,GL_ONE);
            glUniform1i(glGetUniformLocation(quad,"halo"),1);glDrawArrays(GL_TRIANGLES,0,3);
        }
    }
    static final class State implements AutoCloseable {
        final int program=glGetInteger(GL_CURRENT_PROGRAM),vao=glGetInteger(GL_VERTEX_ARRAY_BINDING),buffer=glGetInteger(GL_ARRAY_BUFFER_BINDING),
                target=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),unit=glGetInteger(GL_ACTIVE_TEXTURE),a,b,func=glGetInteger(GL_DEPTH_FUNC),
                sr=glGetInteger(GL_BLEND_SRC_RGB),dr=glGetInteger(GL_BLEND_DST_RGB),sa=glGetInteger(GL_BLEND_SRC_ALPHA),da=glGetInteger(GL_BLEND_DST_ALPHA),
                er=glGetInteger(GL_BLEND_EQUATION_RGB),ea=glGetInteger(GL_BLEND_EQUATION_ALPHA);
        final int[] viewport=new int[4];
        final boolean blend=glIsEnabled(GL_BLEND),cull=glIsEnabled(GL_CULL_FACE),depth=glIsEnabled(GL_DEPTH_TEST),
                mask=glGetBoolean(GL_DEPTH_WRITEMASK),scissor=glIsEnabled(GL_SCISSOR_TEST);
        private final int row=glGetInteger(GL_UNPACK_ROW_LENGTH),skip=glGetInteger(GL_UNPACK_SKIP_ROWS),
            left=glGetInteger(GL_UNPACK_SKIP_PIXELS),alignment=glGetInteger(GL_UNPACK_ALIGNMENT);
        State(){
            if(row!=0)glPixelStorei(GL_UNPACK_ROW_LENGTH,0);
            if(skip!=0)glPixelStorei(GL_UNPACK_SKIP_ROWS,0);
            if(left!=0)glPixelStorei(GL_UNPACK_SKIP_PIXELS,0);
            if(alignment!=4)glPixelStorei(GL_UNPACK_ALIGNMENT,4);
            glGetIntegerv(GL_VIEWPORT,viewport);
            glActiveTexture(GL_TEXTURE0);a=glGetInteger(GL_TEXTURE_BINDING_2D);glActiveTexture(GL_TEXTURE1);b=glGetInteger(GL_TEXTURE_BINDING_2D);
        }
        private int scanBinding=-1;
        void bindScan(int map){
            glActiveTexture(GL_TEXTURE2);
            scanBinding=glGetInteger(GL_TEXTURE_BINDING_2D);
            glBindTexture(GL_TEXTURE_2D,map);
        }
        void target(){glBindFramebuffer(GL_DRAW_FRAMEBUFFER,target);glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);set(GL_SCISSOR_TEST,scissor);}
        static void set(int cap,boolean enabled){if(enabled)glEnable(cap);else glDisable(cap);}
        public void close(){
            if(row!=0)glPixelStorei(GL_UNPACK_ROW_LENGTH,row);
            if(skip!=0)glPixelStorei(GL_UNPACK_SKIP_ROWS,skip);
            if(left!=0)glPixelStorei(GL_UNPACK_SKIP_PIXELS,left);
            if(alignment!=4)glPixelStorei(GL_UNPACK_ALIGNMENT,alignment);
            target();glUseProgram(program);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,buffer);
            if(scanBinding!=-1)bind(2,scanBinding);
            bind(0,a);bind(1,b);glActiveTexture(unit);
            set(GL_BLEND,blend);set(GL_CULL_FACE,cull);set(GL_DEPTH_TEST,depth);glDepthMask(mask);glDepthFunc(func);
            glBlendFuncSeparate(sr,dr,sa,da);glBlendEquationSeparate(er,ea);
        }
    }
    public void close(){
        glDeleteVertexArrays(vao);glDeleteBuffers(vbo);glDeleteBuffers(ibo);glDeleteProgram(mesh);glDeleteProgram(quad);
        glDeleteFramebuffers(fbo);glDeleteTextures(color);glDeleteTextures(depth);glDeleteTextures(atlas);glDeleteTextures(joints);
    }
}
