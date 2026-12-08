package com.betterwhips.client;

import java.lang.reflect.Method;
import java.lang.reflect.Field;

public final class ShaderCompat {
    private static final Object IRIS_API;
    private static final Method IRIS_SHADER_IN_USE;
    private static final Method IRIS_SHADOW_PASS;
    private static final Field OPTIFINE_SHADER_PACK;
    private static final Field OPTIFINE_SHADOW_PASS;

    static {
        Object api = null;
        Method shaderInUse = null;
        Method shadowPass = null;
        for (String apiName : new String[] {
                "net.irisshaders.iris.api.v0.IrisApi",
                "net.coderbot.iris.api.v0.IrisApi"
        }) {
            try {
                Class<?> irisApiClass = Class.forName(apiName);
                Method getInstance = irisApiClass.getMethod("getInstance");
                Object instance = getInstance.invoke(null);
                Method inUse = irisApiClass.getMethod("isShaderPackInUse");
                Method inShadow = null;
                try { inShadow = irisApiClass.getMethod("isRenderingShadowPass"); }
                catch (NoSuchMethodException ignored) { }
                api = instance;
                shaderInUse = inUse;
                shadowPass = inShadow;
                break;
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        IRIS_API = api;
        IRIS_SHADER_IN_USE = shaderInUse;
        IRIS_SHADOW_PASS = shadowPass;
        Field optifinePack = null, optifineShadow = null;
        try {
            Class<?> shaders = Class.forName("net.optifine.shaders.Shaders");
            optifinePack = shaders.getField("shaderPackLoaded");
            optifineShadow = shaders.getField("isShadowPass");
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        OPTIFINE_SHADER_PACK = optifinePack;
        OPTIFINE_SHADOW_PASS = optifineShadow;
    }

    private ShaderCompat() {}

    public static boolean isIrisShaderPackInUse() {
        return invokeBoolean(IRIS_SHADER_IN_USE);
    }

    public static boolean isShaderPackInUse() {
        return isIrisShaderPackInUse() || fieldBoolean(OPTIFINE_SHADER_PACK);
    }

    public static boolean isIrisShadowPass() {
        return invokeBoolean(IRIS_SHADOW_PASS) || fieldBoolean(OPTIFINE_SHADOW_PASS);
    }

    private static boolean fieldBoolean(Field field) {
        if (field == null) return false;
        try { return field.getBoolean(null); }
        catch (ReflectiveOperationException | LinkageError ignored) { return false; }
    }

    private static boolean invokeBoolean(Method method) {
        if (IRIS_API == null || method == null) return false;
        try {
            return Boolean.TRUE.equals(method.invoke(IRIS_API));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
