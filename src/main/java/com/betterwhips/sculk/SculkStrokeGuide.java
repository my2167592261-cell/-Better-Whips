package com.betterwhips.sculk;

import java.util.Arrays;
import net.minecraft.world.phys.Vec3;

/** A crossing, not a destination. Material indices are stable when the rope feeds.
 * No position/velocity servo can act on a link after it has crossed the aim plane. */
final class SculkStrokeGuide {
    private final boolean[] approached, released;
    private static final double DT=SculkWhipSolver.DT;
    private static final double STROKE_SECONDS=SculkWhipMotion.STROKE/20.0;
    // 0.105 s propagation delay, scaled to the sculk stroke, not trainer's 0.24 s.
    private static final double DELAY=.105/STROKE_SECONDS;
    SculkStrokeGuide(int count){approached=new boolean[count];released=new boolean[count];}
    void reset(){Arrays.fill(approached,false);Arrays.fill(released,false);}
    static double clamp(double v,double a,double b){return Math.max(a,Math.min(b,v));}
    static double smooth(double v){v=clamp(v,0,1);return v*v*(3-2*v);}
    void apply(Vec3 eye,Vec3[] points,Vec3[] previous,int first,double length,Vec3 aim,double progress,int sign,boolean carry){
        if(progress<-.351||progress>=1||length<=0)return;
        // Same signed side as Motion.axis and Motion.root, including vertical aim.
        Vec3 forward=aim.normalize(),side=SculkWhipMotion.side(forward).scale(sign>=0?1:-1);
        Vec3 normal=forward.cross(side).normalize();
        double rootRadius=clamp(points[first].distanceTo(eye),.45,1.6);
        for(int i=first+2;i<points.length;i++){
            if(released[i])continue;
            double dist=Math.max(0,length-(points.length-1-i)*SculkWhipSolver.STEP);
            double u=clamp(dist/length,0,1);
            Vec3 relative=points[i].subtract(eye);
            double x=relative.dot(side),z=relative.dot(forward),y=relative.dot(normal);
            Vec3 velocity=points[i].subtract(previous[i]).scale(1/DT);
            if(x<-.08)approached[i]=true;
            // Never brake or pull back a link that has already swept past the ray.
            if(progress>=0&&approached[i]&&x>=0&&z>0&&velocity.dot(side)>0){released[i]=true;continue;}
            double cross=.40+DELAY*u;
            double radius=Math.max(.45,Math.hypot(x,z));
            double angle=Math.atan2(x,z);
            Vec3 tangent=forward.scale(-Math.sin(angle)).add(side.scale(Math.cos(angle)));
            Vec3 radial=forward.scale(Math.cos(angle)).add(side.scale(Math.sin(angle)));
            double tangentSpeed=velocity.dot(tangent);
            double desiredRadius=rootRadius+dist;
            Vec3 acceleration;
            if(progress<0){
                // Short backswing: establish an approach side, but do not snap nodes into place.
                double target=-.82*smooth((progress+.35)/.35);
                double error=Math.atan2(Math.sin(target-angle),Math.cos(target-angle));
                double drive=clamp(error*radius*80-tangentSpeed*3,-480,480);
                if(carry&&angle<-.35&&tangentSpeed>0)drive=Math.max(0,drive);
                acceleration=tangent.scale(drive).add(radial.scale(clamp((desiredRadius-radius)*32,-100,140)));
            }else{
                // Angular trajectory has a NONZERO tangent velocity at the crossing.
                // Correct only forward along the stroke; no negative tangent servo.
                double target=clamp((progress-cross)*3.7,-1.2,1.2);
                double error=Math.atan2(Math.sin(target-angle),Math.cos(target-angle));
                double desiredSpeed=clamp(radius*(4.2/STROKE_SECONDS+error*8),0,125);
                double envelope=1-smooth((progress-.88)/.12);
                double drive=clamp((desiredSpeed-tangentSpeed)*28+Math.max(0,error)*radius*85,0,3100)*envelope;
                // If already on the far side at the scheduled crossing, release as well.
                if(progress>=cross&&x>=0&&z>0){released[i]=true;continue;}
                // Broad radial extension and out-of-plane correction only on approach.
                double gate=Math.exp(-Math.pow((progress-cross)/.15,2));
                double radialDrive=clamp((desiredRadius-radius)*100-velocity.dot(radial)*3,-180,350)*envelope;
                double normalDrive=clamp(-y*(150+900*gate)-velocity.dot(normal)*(5+7*gate),-1000,1000)*envelope;
                acceleration=tangent.scale(drive).add(radial.scale(radialDrive)).add(normal.scale(normalDrive));
            }
            // No previous-position writes: acceleration changes velocity through Verlet integration.
            points[i]=points[i].add(acceleration.scale(DT*DT));
        }
    }
}
