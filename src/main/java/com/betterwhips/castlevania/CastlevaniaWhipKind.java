package com.betterwhips.castlevania;

public enum CastlevaniaWhipKind {
    LEATHER("castlevania_leather_whip", 49.35, 1.5F, 1.0, 1.0, 1.32, 3.0E-8, 1.6E-7, .989, -21.5, .025, .955, true),
    THORN("castlevania_thorn_whip", 57.246, 3F, 0.46, 0.30, 1.0, 2.5E-8, 9.0E-8, .985, -21.5, .026, .955, true),
    CHAIN("castlevania_chain_whip", 54, 6F, 1.95, 1.0, 3.9, 8.0E-9, 8.5E-7, .986, -20.5, .038, .880, false),
    MORNING_STAR("castlevania_morning_star", 69.6, 12F, 1.95, 1.0, 9.8, 8.0E-9, 8.5E-7, .986, -20.5, .040, .880, false),
    FLAME("castlevania_flame_whip", 69.6, 16F, 1.95, 1.0, 9.8, 8.0E-9, 8.5E-7, .986, -20.5, .040, .880, false);

    public static final double FREE_MIN_SPEED=20.0;
    public final String id;
    private final float defaultDamage;
    public final double length, lineMass, endMassRatio, tipMassMultiplier;
    public final double lengthCompliance, bendCompliance, retention, gravity, radius, surfaceRetention;
    public final boolean soft;

    CastlevaniaWhipKind(String id, double length, float damage, double lineMass, double endMassRatio,
                       double tipMassMultiplier, double lengthCompliance, double bendCompliance,
                       double retention, double gravity, double radius, double surfaceRetention, boolean soft) {
        this.id = id;
        this.defaultDamage = damage;
        this.length = length / 16.0;
        this.lineMass = lineMass;
        this.endMassRatio = endMassRatio;
        this.tipMassMultiplier = tipMassMultiplier;
        this.lengthCompliance = lengthCompliance;
        this.bendCompliance = bendCompliance;
        this.retention = retention;
        this.gravity = gravity;
        this.radius = radius;
        this.surfaceRetention = surfaceRetention;
        this.soft = soft;
    }
    public float defaultDamage() { return defaultDamage; }
    public float damage() { return (float)com.betterwhips.config.WhipDamageConfig.castlevaniaDamage(id); }
    public double attackSpeed() { return com.betterwhips.config.WhipDamageConfig.castlevaniaAttackSpeed(id); }
    public double undeadMultiplier() { return com.betterwhips.config.WhipDamageConfig.castlevaniaUndeadMultiplier(id); }
    public int duration() { return CastlevaniaWhipMotion.DURATION; }
    public float undeadDamage(float maxHealth) {
        float base = maxHealth<=20F ? 2.5F : maxHealth<=40F ? 5F : maxHealth<=60F ? 7.5F : maxHealth<=80F ? 10F : 12.5F;
        return (float)(base * undeadMultiplier());
    }
}
