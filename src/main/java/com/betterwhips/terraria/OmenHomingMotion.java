package com.betterwhips.terraria;

import net.minecraft.world.phys.Vec3;
import java.util.Random;

/** Shared deterministic steering for authoritative omen bolts and their client ribbons.
 * The visible arc follows the same moving bolt, not a cosmetic straight line.
 */
public final class OmenHomingMotion {
    private OmenHomingMotion() {}

    /** Start off-axis, mostly sideways/upwards, so observers can see the turn. */
    public static Vec3 launch(int id, Vec3 origin, Vec3 target) {
        Vec3 forward=target.subtract(origin);
        if(forward.lengthSqr()<1.0E-8D)forward=new Vec3(0,0,1);
        forward=forward.normalize();
        Vec3 side=forward.cross(new Vec3(0,1,0));
        if(side.lengthSqr()<1.0E-6D)side=forward.cross(new Vec3(1,0,0));
        side=side.normalize();
        Vec3 rise=side.cross(forward).normalize();
        Random rng=new Random(0x6A09E667F3BCC909L ^ ((long)id*0x9E3779B97F4A7C15L));
        double angle=Math.toRadians(72.0D+rng.nextDouble()*27.0D);
        double rotation=Math.PI*(0.19D+rng.nextDouble()*0.62D);
        // Mirror half the shots to the other side while retaining an upward arc.
        double lateral=(rng.nextBoolean()?1.0D:-1.0D)*Math.cos(rotation);
        Vec3 away=side.scale(lateral).add(rise.scale(Math.sin(rotation))).normalize();
        return forward.scale(Math.cos(angle)).add(away.scale(Math.sin(angle))).normalize();
    }

    /** A strict angular-speed limit produces a finite-radius, smoothly bending turn. */
    public static Vec3 steer(Vec3 direction, Vec3 toTarget, int age) {
        if(toTarget.lengthSqr()<1.0E-8D)return direction;
        Vec3 current=direction.normalize(),desired=toTarget.normalize();
        double dot=Math.max(-1.0D,Math.min(1.0D,current.dot(desired)));
        double angle=Math.acos(dot);
        if(angle<1.0E-6D)return desired;
        double distance=toTarget.length();
        double near=Math.max(0.0D,Math.min(1.0D,(2.6D-distance)/2.6D));
        double maxTurn=0.105D+Math.min(12,Math.max(0,age))*0.019D+0.38D*near;
        if(angle<=maxTurn)return desired;
        Vec3 tangent=desired.subtract(current.scale(dot));
        if(tangent.lengthSqr()<1.0E-10D){
            tangent=current.cross(new Vec3(0,1,0));
            if(tangent.lengthSqr()<1.0E-10D)tangent=current.cross(new Vec3(1,0,0));
        }
        tangent=tangent.normalize();
        return current.scale(Math.cos(maxTurn)).add(tangent.scale(Math.sin(maxTurn))).normalize();
    }

    /** Double the whole speed curve, including acceleration and approach braking. */
    public static double speed(int age,double distance){
        return 2.0D * Math.min(Math.min(0.87D,0.47D+age*0.017D),
                Math.max(0.20D,distance*0.40D));
    }
}
