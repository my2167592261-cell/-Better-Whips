package com.betterwhips.terraria;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

public final class TerrariaWhipGeometryAnchor {
    public static final double DARK_HANDLE_LENGTH = 12.0D / 16.0D;

    private TerrariaWhipGeometryAnchor() {}

    public static Vec3 anchor(LivingEntity player, InteractionHand hand, float partial) {
        return trajectoryOrigin(player, hand, partial, TerrariaWhipMotion.Kind.DARK_HARVEST, player.getViewVector(partial));
    }

    public static Vec3 anchor(LivingEntity player, InteractionHand hand, float partial, TerrariaWhipMotion.Kind kind) {
        return trajectoryOrigin(player, hand, partial, kind, player.getViewVector(partial));
    }

    public static Vec3 anchor(LivingEntity player, InteractionHand hand, float partial,
                              TerrariaWhipMotion.Kind kind, Vec3 initialAim) {
        return trajectoryOrigin(player, hand, partial, kind, initialAim);
    }

    public static Vec3 trajectoryOrigin(LivingEntity player, InteractionHand hand, float partial,
                                        TerrariaWhipMotion.Kind kind, Vec3 initialAim) {
        Vec3 forward = direction(player, partial, initialAim);
        Vec3 right = horizontalRight(forward);
        double side = side(player, hand);
        double advance = kind == TerrariaWhipMotion.Kind.POSSESSION ? 0.77D : 0.65D;
        double drop = kind == TerrariaWhipMotion.Kind.POSSESSION ? 0.28D : 0.33D;
        return player.getEyePosition(partial).add(right.scale(side * 0.34D))
                .add(0.0D, -drop, 0.0D).add(forward.scale(advance));
    }

    public static float darkArmPitch(double terrariaTick) {
        float p = Mth.clamp((float)(terrariaTick / TerrariaWhipMotion.REAPER_DURATION), 0.0F, 1.0F);
        if (p < 0.16F) return Mth.lerp(smooth(p / 0.16F), -0.42F, -1.45F);
        if (p < 0.78F) return Mth.lerp(smooth((p - 0.16F) / 0.62F), -1.45F, 0.38F);
        return Mth.lerp(smooth((p - 0.78F) / 0.22F), 0.38F, -0.42F);
    }

    public static float darkArmPitch(double terrariaTick, Vec3 initialAim) {
        Vec3 aim = initialAim != null && initialAim.lengthSqr() > 1.0E-8D
                ? initialAim.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double incline = Math.atan2(-aim.y, Math.sqrt(aim.x * aim.x + aim.z * aim.z));
        return Mth.clamp(darkArmPitch(terrariaTick) + (float) incline, -1.48F, 1.30F);
    }

    public static Vec3 darkForward(TerrariaWhipMotion.Attack motion, double terrariaTick) {
        double t = Mth.clamp(terrariaTick, 1.0D, TerrariaWhipMotion.REAPER_DURATION - 1.0D);
        Vec3[] curve = motion.sample(0, t, Vec3.ZERO);
        if (curve.length >= 6) {
            Vec3 front = curve[5].subtract(curve[0]);
            if (front.lengthSqr() > 1.0E-10D) return front.normalize();
        }
        return motion.aim;
    }

    public static float darkArmPitch(TerrariaWhipMotion.Attack motion, double terrariaTick) {
        return darkArmPitch(motion, darkForward(motion, terrariaTick));
    }

    private static float darkArmPitch(TerrariaWhipMotion.Attack motion, Vec3 direction) {
        Vec3 horizontalAim = new Vec3(motion.aim.x, 0.0D, motion.aim.z);
        if (horizontalAim.lengthSqr() < 1.0E-8D) horizontalAim = new Vec3(0.0D, 0.0D, 1.0D);
        horizontalAim = horizontalAim.normalize();
        double along = direction.dot(horizontalAim);
        double incline = Math.atan2(direction.y, along);
        return (float)(-Math.PI * 0.5D - incline);
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public static Vec3 palm(LivingEntity player, InteractionHand hand, float partial,
                            TerrariaWhipMotion.Kind kind, Vec3 initialAim, double terrariaTick) {
        Vec3 aim = direction(player, partial, initialAim);
        Vec3 bodyForward = Vec3.directionFromRotation(0.0F,
                Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        Vec3 right = horizontalRight(bodyForward);
        Vec3 shoulder = player.getEyePosition(partial).add(right.scale(side(player, hand) * 0.34D))
                .add(bodyForward.scale(0.04D)).add(0.0D, -0.28D, 0.0D);
        if (kind == TerrariaWhipMotion.Kind.POSSESSION) {
            return shoulder.add(aim.scale(0.66D));
        }
        Vec3 horizontal = new Vec3(aim.x, 0.0D, aim.z);
        if (horizontal.lengthSqr() < 1.0E-8D) horizontal = bodyForward;
        horizontal = horizontal.normalize();
        double pitch = darkArmPitch(terrariaTick, aim);
        Vec3 armDirection = horizontal.scale(-Math.sin(pitch)).add(0.0D, -Math.cos(pitch), 0.0D);
        return shoulder.add(armDirection.scale(0.66D));
    }

    public static Vec3 palm(LivingEntity player, InteractionHand hand, float partial,
                            TerrariaWhipMotion.Attack motion, double terrariaTick) {
        return darkPalm(player, hand, partial, motion, darkForward(motion, terrariaTick));
    }

    private static Vec3 darkPalm(LivingEntity player, InteractionHand hand, float partial,
                                 TerrariaWhipMotion.Attack motion, Vec3 forward) {
        Vec3 bodyForward = Vec3.directionFromRotation(0.0F,
                Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot));
        Vec3 horizontal = new Vec3(motion.aim.x, 0.0D, motion.aim.z);
        if (horizontal.lengthSqr() < 1.0E-8D) horizontal = bodyForward;
        horizontal = horizontal.normalize();
        Vec3 right = horizontalRight(bodyForward);
        Vec3 shoulder = player.getEyePosition(partial).add(right.scale(side(player, hand) * 0.34D))
                .add(bodyForward.scale(0.04D)).add(0.0D, -0.28D, 0.0D);
        double pitch = darkArmPitch(motion, forward);
        Vec3 arm = horizontal.scale(-Math.sin(pitch)).add(0.0D, -Math.cos(pitch), 0.0D);
        return shoulder.add(arm.scale(0.625D));
    }

    public record DarkRenderPose(Vec3[] points, Vec3 palm, Vec3 forward) {}

    /** Render-only preparation: reuse the local curve for the handle and palm.
     * Collision sampling keeps its existing world-space path. At the first and
     * last frame, retain darkForward's original clamped-time handle direction. */
    public static DarkRenderPose sampleDarkRenderPose(TerrariaWhipMotion.Attack motion,
                                                      double terrariaTick, LivingEntity holder,
                                                      InteractionHand hand, float partial) {
        Vec3[] points = motion.sample(0, terrariaTick, Vec3.ZERO);
        if (points.length < 2) return new DarkRenderPose(points, Vec3.ZERO, motion.aim);
        double handleTick = Mth.clamp(terrariaTick, 1.0D, TerrariaWhipMotion.REAPER_DURATION - 1.0D);
        Vec3[] handleCurve = handleTick == terrariaTick ? points : motion.sample(0, handleTick, Vec3.ZERO);
        Vec3 forward = motion.aim;
        if (handleCurve.length >= 6) {
            Vec3 front = handleCurve[5].subtract(handleCurve[0]);
            if (front.lengthSqr() > 1.0E-10D) forward = front.normalize();
        }
        Vec3 palm = darkPalm(holder, hand, partial, motion, forward);
        Vec3 tip = palm.add(forward.scale(DARK_HANDLE_LENGTH));
        for (int i = 0; i < points.length; i++) points[i] = points[i].add(tip);
        return new DarkRenderPose(points, palm, forward);
    }

    public static Vec3 handleDirection(Vec3[] raw, Vec3 origin, Vec3 fallback) {
        for (int i = 1; i < raw.length; i++) {
            Vec3 diff = raw[i].subtract(origin);
            if (diff.lengthSqr() > 1.0E-7D) return diff.normalize();
        }
        return fallback.lengthSqr() > 1.0E-8D ? fallback.normalize() : new Vec3(0.0D, 0.0D, -1.0D);
    }

    public static Vec3[] sampleAttached(TerrariaWhipMotion.Attack motion, int lash, double terrariaTick,
                                         LivingEntity holder, InteractionHand hand, float partial) {
        Vec3 origin = trajectoryOrigin(holder, hand, partial, motion.kind, motion.aim);
        Vec3[] points = motion.sample(lash, terrariaTick, origin);
        if (points.length < 2) return points;
        if (motion.kind == TerrariaWhipMotion.Kind.DARK_HARVEST) {
            Vec3 palm = palm(holder, hand, partial, motion, terrariaTick);
            Vec3 tip = palm.add(darkForward(motion, terrariaTick).scale(DARK_HANDLE_LENGTH));
            Vec3 translation = tip.subtract(points[0]);
            for (int i = 0; i < points.length; i++) points[i] = points[i].add(translation);
        }
        return points;
    }

    private static Vec3 direction(LivingEntity holder, float partial, Vec3 initialAim) {
        return initialAim != null && initialAim.lengthSqr() > 1.0E-8D
                ? initialAim.normalize() : holder.getViewVector(partial).normalize();
    }

    private static Vec3 horizontalRight(Vec3 forward) {
        Vec3 right = forward.cross(new Vec3(0.0D, 1.0D, 0.0D));
        return right.lengthSqr() > 1.0E-8D ? right.normalize() : new Vec3(1.0D, 0.0D, 0.0D);
    }

    private static double side(LivingEntity holder, InteractionHand hand) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND
                ? holder.getMainArm() : holder.getMainArm().getOpposite();
        return arm == HumanoidArm.RIGHT ? 1.0D : -1.0D;
    }
}
