package com.betterwhips.sculk;

/** Base damage values: Minecraft experience LEVEL, not accumulated XP points. */
public final class SculkWhipDamage {
    private SculkWhipDamage() {}
    public static float melee(int level) {
        return level <= 10 ? 0f : (float)com.betterwhips.config.WhipDamageConfig.sculkMelee(level <= 20 ? 0 : level <= 30 ? 1 : 2);
    }
    public static float sonic(int level, boolean active) {
        if (!active || level <= 10) return 0f;
        return (float)com.betterwhips.config.WhipDamageConfig.sculkSonic(level <= 20 ? 0 : level <= 30 ? 1 : 2);
    }
    public static boolean canUse(int level) { return level > 10; }
    /** XP points, not levels. Round up because vanilla XP is integral. */
    public static int experienceCost(double actualDamage) {
        return Double.isFinite(actualDamage) && actualDamage > 0 ? (int)Math.ceil(actualDamage) : 0;
    }
    public static int killReward(float maxHealth) {
        return Float.isFinite(maxHealth) && maxHealth > 0 ? (int)Math.floor(maxHealth) : 0;
    }
    public static final float BASE_KNOCKBACK = .4f;
    public static final float FINAL_KNOCKBACK_MULTIPLIER = 2f;
}
