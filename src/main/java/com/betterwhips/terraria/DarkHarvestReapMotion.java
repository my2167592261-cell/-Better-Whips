package com.betterwhips.terraria;

import net.minecraft.world.phys.Vec3;

/** Identical homing step on both sides; only the server decides arrivals/damage. */
public final class DarkHarvestReapMotion {
    public static final int IMPACT_EVENT = -2;
    public static final int WHIP_HIT_EVENT = -3;
    public static final double SPEED = 1.8D;
    public static final int MAX_HOP_TICKS = 60;
    public static final int MAX_CHAIN_TICKS = 180;

    private DarkHarvestReapMotion() {}

    public static Vec3 advance(Vec3 position, Vec3 target) {
        Vec3 delta = target.subtract(position);
        double distance = delta.length();
        if (distance < 1.0E-8D) return target;
        double step = Math.min(SPEED, distance);
        return distance <= step + 1.0E-8D ? target : position.add(delta.scale(step / distance));
    }

    public static boolean arrived(Vec3 position, Vec3 target) {
        return position.distanceToSqr(target) < 1.0E-8D;
    }
}
