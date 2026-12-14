package com.betterwhips.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class WhipShaderpackOcclusion {
    private WhipShaderpackOcclusion() {}
    private record Query(Level level,Entity holder,Vec3 camera,Vec3 midpoint,double nearDistanceSq){}
    private static final java.util.Map<Query,Boolean> CACHE=new java.util.HashMap<>();
    private static long cachedFrame=Long.MIN_VALUE;
    static void beginFrame(){CACHE.clear();cachedFrame=WhipRenderDiagnostics.frameId();}
    private static boolean query(Level level,Vec3 camera,Vec3 midpoint,Entity holder,double nearDistanceSq){
        if(!WhipRenderDiagnostics.inFrame())return test(level,camera,midpoint,holder,nearDistanceSq);
        long frame=WhipRenderDiagnostics.frameId();if(frame!=cachedFrame){cachedFrame=frame;CACHE.clear();}
        Query key=new Query(level,holder,camera,midpoint,nearDistanceSq);Boolean found=CACHE.get(key);if(found!=null)return found;
        boolean result=test(level,camera,midpoint,holder,nearDistanceSq);if(CACHE.size()<8192)CACHE.put(key,result);return result;
    }

    static boolean visible(Level level, Vec3 camera, Vec3 start, Vec3 end, Entity holder) {
        return visible(level, camera, start, end, holder, .49D);
    }

    static boolean visibleWater(Level level, Vec3 camera, Vec3 point, Entity holder) {
        return visible(level, camera, point, point, holder, .0004D);
    }

    private static boolean visible(Level level, Vec3 camera, Vec3 start, Vec3 end,
                                   Entity holder, double nearDistanceSq) {
        if (!ShaderCompat.isIrisShaderPackInUse() ||
                Boolean.getBoolean("betterwhips.iris.disableCpuOcclusion")) return true;
        if (level == null || camera == null || start == null || end == null) return true;
        Vec3 midpoint = start.lerp(end, .5D);
        long started=WhipRenderDiagnostics.start();
        try{return query(level,camera,midpoint,holder,nearDistanceSq);}finally{WhipRenderDiagnostics.end(WhipRenderDiagnostics.Kind.OCCLUSION,started);}
    }
    private static boolean test(Level level,Vec3 camera,Vec3 midpoint,Entity holder,double nearDistanceSq){
        double distanceSq = camera.distanceToSqr(midpoint);
        if (distanceSq < nearDistanceSq) return true;
        if (!Double.isFinite(distanceSq)) return false;
        double tolerance = nearDistanceSq < .01D ? .00005D : .01D;
        BlockHitResult block = level.clip(new ClipContext(camera, midpoint,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, holder));
        if (block.getType() == HitResult.Type.BLOCK &&
                camera.distanceToSqr(block.getLocation()) + tolerance < distanceSq) return false;
        if (distanceSq > 400D) return true;
        AABB broadphase = new AABB(camera, midpoint).inflate(.08D);
        for (Entity entity : level.getEntities(holder, broadphase,
                candidate -> candidate.isPickable() && !candidate.isSpectator())) {
            if (entity.getBoundingBox().inflate(.015D).clip(camera, midpoint)
                    .filter(hit -> camera.distanceToSqr(hit) + tolerance < distanceSq).isPresent()) return false;
        }
        return true;
    }
}
