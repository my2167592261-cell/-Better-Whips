package com.betterwhips.relay;

import static com.betterwhips.config.RelayOption.*;

public final class RelayRules {
    public static final int CAST=10;
    public static final float SIZE=2f;
    public static final double RADIUS=24*SIZE, HEIGHT=24*SIZE, REACH=5.6*SIZE, Q_REACH=5.2*SIZE,Q_HALF_WIDTH=.82*SIZE;
    public static int recast(){return Math.min(LIFE.ticks()-1,DELAY.ticks());}
    public static float darknessMelee(float current){
        return Float.isFinite(current)&&current>0?current*CURRENT.fraction():0;
    }
    public static float darknessMagic(float lost){
        return Float.isFinite(lost)&&lost>0?lost*EXTRA.fraction():0;
    }

    public static int period(double speed){return (int)Math.ceil(20/Math.max(.6,Math.min(4,speed)));}
    public static float lampScale(float width,float height){

        return (float)Math.max(.42,Math.min(3.6,Math.sqrt(.42*width/.6+.58*height/1.8)));
    }
    public static float limit(float health){return health*CAP.fraction();}
    public static float shield(float initial,int elapsed){
        return elapsed>=LIFE.ticks()?0:initial;
    }
    public static float damage(float attack,boolean q,int count){
        return damage(attack,q,count,0);
    }
    public static float damage(float attack,boolean q,int count,float enchantment){
        return damage(attack,q,count,enchantment,13f);
    }
    public static float damage(float attack,boolean q,int count,float enchantment,float baseAttack){

        return q?Math.max(0f,(float)SMASH.n()+(attack-baseAttack)+enchantment)*(count==1?(float)MULTI.n():1):attack+enchantment;
    }
    public static double impulse(double attribute,int levels){
        return FORCE.n()+Math.max(0,attribute)+.5*Math.max(0,levels);
    }
    public static net.minecraft.world.phys.Vec3 afterImpact(net.minecraft.world.phys.Vec3 incoming,
            net.minecraft.world.phys.Vec3 direction,double strength){
        return incoming.add(direction.normalize().scale(strength));
    }
    static String slamCue(int hits,boolean solid,int time,int span){
        if(!solid&&time<Math.round(span*RelayPlunge.END))return null;
        return hits==0?"smash":hits==1?"single":"multi";
    }
    public static float bonusMagic(float loss,boolean slam){
        return Float.isFinite(loss)&&loss>0?loss*(slam?ARCANE.fraction():MAGIC.fraction()):0;
    }
    public static double clipFrame(int anim,double t){
        t=Math.max(0,Math.min(1,t));
        if(anim==1)return t<.5?48*t:24+38*(t-.5);
        return t<.6?30*t:18+30*(t-.6);
    }
}
