package com.betterwhips.physics;

public final class SeaRippleWhipTuning {
    public static final double BASE_REACH=4.375, EMPOWERED_REACH=4.375, BLADE_REACH=6.0;
    public static final int BLADE_COOLDOWN=80, EMPOWER_TICKS=80;
    public static final double WATER_ATTACK_SPEED_BONUS=.35;
    // One authoritative gate for both actions, evaluated after the last
    // contact step of the preceding stroke (the server then marks it idle).
    public static boolean canStart(long now,long attackReady,long bladeReady,boolean active,boolean blade){
        return !active && now>=attackReady && (!blade || now>=bladeReady);
    }
    public static int duration(boolean blade,int period){return blade?9:Math.max(6,Math.min(16,Math.max(5,period)));}
    public static int attackCooldown(boolean blade,int period){return Math.max(Math.max(5,period),duration(blade,period));}
    private SeaRippleWhipTuning() {}
}
