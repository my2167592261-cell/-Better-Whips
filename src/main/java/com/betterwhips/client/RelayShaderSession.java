package com.betterwhips.client;

import com.betterwhips.config.WhipShadowConfig;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;

final class RelayShaderSession {
    private interface Resume { void run() throws ReflectiveOperationException; }
    private static Resume resume;
    private static boolean inside;
    static void tick(boolean requested){
        boolean next=requested&&WhipShadowConfig.pauseRealmShaders();
        if(next==inside)return;
        inside=next;
        if(!next){restore();return;}
        if(!ShaderCompat.isShaderPackInUse())return;
        try{
            if(ShaderCompat.isIrisShaderPackInUse())pauseIris();
            else pauseOptifine();
        }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            LogUtils.getLogger().warn("Realm cannot suspend this shader pipeline. Keeping pack-compatible effects.",ex);
            restore();
        }
    }
    private static void restore(){
        Resume previous=resume;
        resume=null;
        if(previous==null)return;
        try{previous.run();}
        catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
            LogUtils.getLogger().warn("Shader pipeline restore failed. Reload the pack from video settings.",ex);
        }
    }
    private static void pauseIris() throws ReflectiveOperationException {
        Class<?> iris;
        try{iris=Class.forName("net.irisshaders.iris.Iris");}
        catch(ClassNotFoundException legacy){iris=Class.forName("net.coderbot.iris.Iris");}
        Object cfg=iris.getMethod("getIrisConfig").invoke(null);
        Method enabled=cfg.getClass().getMethod("areShadersEnabled");
        if(!Boolean.TRUE.equals(enabled.invoke(cfg)))return;
        Object manager=iris.getMethod("getPipelineManager").invoke(null);
        Object dim=iris.getMethod("getCurrentDimension").invoke(null);
        Method destroy=manager.getClass().getMethod("destroyPipeline");
        Method prepare=manager.getClass().getMethod("preparePipeline",dim.getClass());
        Method load=iris.getMethod("loadShaderpack"),reload=iris.getMethod("reload");
        Method toggle=cfg.getClass().getMethod("setShadersEnabled",boolean.class);
        resume=()->{
            if(Boolean.TRUE.equals(enabled.invoke(cfg))&&!ShaderCompat.isIrisShaderPackInUse())reload.invoke(null);
        };
        destroy.invoke(manager);
        try{
            toggle.invoke(cfg,false);
            load.invoke(null);
        }finally{toggle.invoke(cfg,true);}
        prepare.invoke(manager,dim);
    }
    private static void pauseOptifine() throws ReflectiveOperationException {
        Class<?> shaders=Class.forName("net.optifine.shaders.Shaders");
        Method get=shaders.getMethod("getShaderPackName"),set=shaders.getMethod("setShaderPack",String.class);
        Method unload=shaders.getMethod("uninit");
        String name=(String)get.invoke(null);
        if(name==null||name.isEmpty()||"OFF".equalsIgnoreCase(name))return;
        resume=()->{
            if("OFF".equalsIgnoreCase((String)get.invoke(null))){
                unload.invoke(null);
                set.invoke(null,name);
            }
        };
        unload.invoke(null);
        set.invoke(null,"OFF");
    }
}
